package com.personalsecretary.app.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Deterministic on-device financial forecasting & Debit Card earnings inference engine.
 *
 * Computes exact, reproducible predictions locally from the synced SQLite Day Book so Gemini AI
 * reasons over verified figures instead of performing raw arithmetic on spreadsheet rows:
 * 1. Salary vs. side-income & non-earned credit separation directly from `Debit Card` credit rows.
 * 2. Recurring bill and payday cadence detection across prior months.
 * 3. Day-of-week weighted month-end spend & closing-balance projection (low / base / high).
 * 4. 3-month and 6-month forward cash-flow, savings, runway, and net-worth trajectories.
 * 5. Category velocity drift detection against the 3-month rolling norm.
 */
object CashFlowForecastEngine {

    private val isoFmt = DateTimeFormatter.ISO_LOCAL_DATE
    private val monthLabelFmt = DateTimeFormatter.ofPattern("MMM yy", Locale.US)

    private enum class CreditBucket {
        SALARY,
        SIDE_INCOME,
        NON_EARNED_CREDIT
    }

    private val salaryKeywords = listOf(
        "salary", "payroll", "paycheck", "stipend", "wages", "remuneration",
        "monthly pay", "sal-", "sal ", "net pay", "staff pay"
    )

    private val nonEarnedCreditKeywords = listOf(
        "ssf", "loan", "disburs", "refund", "reversal", "revers", "cashback",
        "self transfer", "own account", "internal transfer", "return", "repay",
        "reimbursement", "borrowed", "advance return", "emi reverse"
    )

    private val sideIncomeKeywords = listOf(
        "freelance", "consult", "bonus", "commission", "dividend", "interest",
        "rent", "profit", "project", "client", "invoice", "upwork", "fiverr",
        "gig", "overtime", "allowance", "incentive", "earning", "payout",
        "royalty", "sales", "side", "tutor", "design", "dev"
    )

    fun computeForecast(
        transactions: List<TransactionRecord>,
        ssf: SsfSummary,
        profile: SecretaryProfile,
        today: LocalDate = LocalDate.now(),
        clientPayableEscrowTotal: Double = 0.0,
        ipoActiveHoldTotal: Double = 0.0
    ): CashFlowForecast? {
        val validDebitTxns = transactions
            .filter { it.accountType == AccountType.DEBIT && it.dateIso.length == 10 && it.dateIso != "0000-00-00" }
            .sortedBy { it.dateIso }
        if (validDebitTxns.isEmpty()) return null

        val validSiddharthaTxns = transactions
            .filter { it.accountType == AccountType.SIDDHARTHA && it.dateIso.length == 10 && it.dateIso != "0000-00-00" }
            .sortedBy { it.dateIso }
        val validMyraTxns = transactions
            .filter { it.accountType == AccountType.MYRA_NABIL && it.dateIso.length == 10 && it.dateIso != "0000-00-00" }
            .sortedBy { it.dateIso }
        val validOtherBankTxns = transactions
            .filter { it.accountType == AccountType.OTHER_BANK && it.dateIso.length == 10 && it.dateIso != "0000-00-00" }
            .sortedBy { it.dateIso }
        val validCashWalletTxns = transactions
            .filter { it.accountType == AccountType.CASH_WALLET && it.dateIso.length == 10 && it.dateIso != "0000-00-00" }
            .sortedBy { it.dateIso }
        val validShopCreditTxns = transactions
            .filter { it.accountType == AccountType.SHOP_CREDIT && it.dateIso.length == 10 && it.dateIso != "0000-00-00" }
            .sortedBy { it.dateIso }
        val validWifeCashTxns = transactions
            .filter { it.accountType == AccountType.WIFE_CASH && it.dateIso.length == 10 && it.dateIso != "0000-00-00" }
            .sortedBy { it.dateIso }

        val unpaidShopCreditTotal = DayBookParserAndHygiene.round2(
            validShopCreditTxns.filter { it.isUnpaidShopCredit }.sumOf { it.debit }
        )
        val cashWalletBalance = DayBookParserAndHygiene.round2(
            validCashWalletTxns.sumOf { it.credit - it.debit }
        )
        val siddharthaBalance = validSiddharthaTxns.lastOrNull { it.balance != 0.0 }?.balance
            ?: validSiddharthaTxns.lastOrNull()?.balance
            ?: 0.0
        val myraBalance = validMyraTxns.lastOrNull()?.balance ?: 0.0

        // Spending pool excludes Self Transfers (including cross-bank Nabil<->Siddhartha transfers,
        // ATM->CashWallet, Khata-settled rows, and Namaste Travel Client Pass-Throughs).
        val consumptionBankTxns = (
            validDebitTxns + validSiddharthaTxns + validMyraTxns +
                validOtherBankTxns + validCashWalletTxns + validShopCreditTxns
            )
            .filterNot { DayBookParserAndHygiene.isNonConsumptionTransfer(it) }
            .sortedBy { it.dateIso }
        val allConsumptionSpendTxns = (consumptionBankTxns + validWifeCashTxns).sortedBy { it.dateIso }

        val creditCardBalance = transactions
            .lastOrNull { it.accountType == AccountType.CREDIT }
            ?.balance ?: 0.0
        val currentDebitBalance = DayBookParserAndHygiene.round2(
            validDebitTxns.last().balance + siddharthaBalance + myraBalance
        )
        val currentYm = YearMonth.from(today)
        val currentMonthKey = currentYm.toString()
        val daysInMonth = currentYm.lengthOfMonth()
        val daysElapsed = today.dayOfMonth.coerceIn(1, daysInMonth)
        val daysRemaining = (daysInMonth - daysElapsed).coerceAtLeast(0)

        val txnsByMonth = validDebitTxns.groupBy { it.dateIso.substring(0, 7) }
        val bankSpendByMonth = consumptionBankTxns.groupBy { it.dateIso.substring(0, 7) }
        val allSpendByMonth = allConsumptionSpendTxns.groupBy { it.dateIso.substring(0, 7) }
        val completedMonths = txnsByMonth.keys
            .filter { it < currentMonthKey }
            .sorted()
        val recentCompleted6 = completedMonths.takeLast(6)
        val recentCompleted3 = completedMonths.takeLast(3)

        // 1. Earnings & Salary inference directly from Debit Card credits
        val earnings = computeEarningsBreakdown(
            validDebitTxns = validDebitTxns,
            txnsByMonth = txnsByMonth,
            bankSpendByMonth = bankSpendByMonth,
            currentMonthKey = currentMonthKey,
            recentCompleted6 = recentCompleted6,
            daysRemaining = daysRemaining
        )

        // 2. Recurring bill & recurring income cadence detection
        val recurringItems = detectRecurringCashFlows(
            validDebitTxns = validDebitTxns,
            consumptionBankTxns = consumptionBankTxns,
            currentMonthKey = currentMonthKey,
            today = today
        )

        val upcomingBills = recurringItems.filter { !it.isIncome && !it.alreadyOccurredThisMonth }
        val expectedUpcomingBills = DayBookParserAndHygiene.round2(
            upcomingBills.sumOf { it.typicalAmount }
        )

        // 3. Day-of-week weighted spending velocity (last 60 days up to today, consumption only)
        val windowStart = today.minusDays(59)
        val dailyTotalsMap = consumptionBankTxns
            .filter { it.debit > 0.0 }
            .mapNotNull { tx ->
                val date = parseIsoDate(tx.dateIso) ?: return@mapNotNull null
                if (date.isBefore(windowStart) || date.isAfter(today)) null else date to tx.debit
            }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, list) -> list.sum() }

        val weekdaySpends = mutableListOf<Double>()
        val weekendSpends = mutableListOf<Double>()
        var cursor = windowStart
        while (!cursor.isAfter(today)) {
            val spend = dailyTotalsMap[cursor] ?: 0.0
            if (isWeekend(cursor.dayOfWeek)) {
                weekendSpends += spend
            } else {
                weekdaySpends += spend
            }
            cursor = cursor.plusDays(1)
        }
        val weekdayAvg = DayBookParserAndHygiene.round2(
            winsorizedDailyMean(weekdaySpends)
        )
        val weekendAvg = DayBookParserAndHygiene.round2(
            if (weekendSpends.isNotEmpty()) winsorizedDailyMean(weekendSpends) else weekdayAvg
        )

        // Current month actuals (own-bank consumption excluding self/inter-bank transfers)
        val currentMonthTxns = txnsByMonth[currentMonthKey].orEmpty()
        val currentMonthSpendTxns = bankSpendByMonth[currentMonthKey].orEmpty()
        val spentToDate = DayBookParserAndHygiene.round2(currentMonthSpendTxns.sumOf { it.debit })
        val incomeToDate = DayBookParserAndHygiene.round2(
            currentMonthTxns
                .filter { it.credit > 0.0 && classifyDebitCardCredit(it) != CreditBucket.NON_EARNED_CREDIT }
                .sumOf { it.credit }
        )

        // Count remaining weekdays & weekend days in current month
        var remWeekdays = 0
        var remWeekends = 0
        for (offset in 1..daysRemaining) {
            val d = today.plusDays(offset.toLong())
            if (isWeekend(d.dayOfWeek)) remWeekends++ else remWeekdays++
        }

        // Blend historical day-of-week pace with current month observed pace so sudden shifts reflect cleanly
        val currentMonthDailyPace = spentToDate / daysElapsed.toDouble()
        val histDowRemaining = (remWeekdays * weekdayAvg) + (remWeekends * weekendAvg)
        val currentPaceRemaining = daysRemaining * currentMonthDailyPace

        val currentPaceWeight = when {
            daysElapsed >= 15 -> 0.55
            daysElapsed >= 7 -> 0.40
            else -> 0.25
        }
        val blendedVariableRemaining = if (recentCompleted3.isNotEmpty() && (weekdayAvg > 0.0 || weekendAvg > 0.0)) {
            (histDowRemaining * (1.0 - currentPaceWeight)) + (currentPaceRemaining * currentPaceWeight)
        } else {
            currentPaceRemaining
        }

        // Prevent double-counting recurring bills inside variable remaining spend
        val adjustedVariableRemaining = DayBookParserAndHygiene.round2(
            max(0.0, blendedVariableRemaining - (expectedUpcomingBills * 0.45))
        )
        val projectedTotalSpend = DayBookParserAndHygiene.round2(
            spentToDate + adjustedVariableRemaining + expectedUpcomingBills
        )

        // Uncertainty spread based on historical monthly consumption spend standard deviation (clamped 8%–28%)
        val historicalMonthlySpends = recentCompleted6.map { m ->
            bankSpendByMonth[m].orEmpty().sumOf { it.debit }
        }.filter { it > 0.0 }
        val spendCv = computeCv(historicalMonthlySpends).coerceIn(0.08, 0.28)
        val remFraction = daysRemaining.toDouble() / daysInMonth.toDouble()
        val remainingSpread = max(adjustedVariableRemaining + expectedUpcomingBills, 0.0) * spendCv * max(0.55, remFraction)

        val projectedSpendLow = DayBookParserAndHygiene.round2(
            max(spentToDate, projectedTotalSpend - remainingSpread)
        )
        val projectedSpendHigh = DayBookParserAndHygiene.round2(
            projectedTotalSpend + remainingSpread
        )

        val projectedTotalIncome = DayBookParserAndHygiene.round2(
            incomeToDate + earnings.expectedRemainingIncomeThisMonth
        )
        val expectedRemainingSpend = DayBookParserAndHygiene.round2(
            (projectedTotalSpend - spentToDate).coerceAtLeast(0.0)
        )
        val reservedPayables = DayBookParserAndHygiene.round2(unpaidShopCreditTotal + clientPayableEscrowTotal)
        val projectedClosingBalance = DayBookParserAndHygiene.round2(
            currentDebitBalance + earnings.expectedRemainingIncomeThisMonth - expectedRemainingSpend - reservedPayables
        )
        val projectedBalanceLow = DayBookParserAndHygiene.round2(
            currentDebitBalance + (earnings.expectedRemainingIncomeThisMonth * 0.85) - (projectedSpendHigh - spentToDate).coerceAtLeast(0.0) - reservedPayables
        )
        val projectedBalanceHigh = DayBookParserAndHygiene.round2(
            currentDebitBalance + (earnings.expectedRemainingIncomeThisMonth * 1.10) - (projectedSpendLow - spentToDate).coerceAtLeast(0.0) - reservedPayables
        )

        val budget = profile.monthlySpendBudget.coerceAtLeast(1.0)
        val projectedBudgetPct = DayBookParserAndHygiene.round2((projectedTotalSpend / budget) * 100.0)
        val budgetVariance = DayBookParserAndHygiene.round2(budget - projectedTotalSpend)
        val safeDailyCapRemaining = if (daysRemaining > 0) {
            DayBookParserAndHygiene.round2(((budget - spentToDate - expectedUpcomingBills) / daysRemaining.toDouble()).coerceAtLeast(0.0))
        } else {
            DayBookParserAndHygiene.round2((budget - spentToDate).coerceAtLeast(0.0))
        }

        val monthEnd = MonthEndForecast(
            monthKey = currentMonthKey,
            daysElapsed = daysElapsed,
            daysRemaining = daysRemaining,
            spentToDate = spentToDate,
            projectedVariableRemaining = adjustedVariableRemaining,
            expectedUpcomingBills = expectedUpcomingBills,
            projectedTotalSpend = projectedTotalSpend,
            projectedSpendLow = projectedSpendLow,
            projectedSpendHigh = projectedSpendHigh,
            projectedBudgetPercent = projectedBudgetPct,
            budgetVariance = budgetVariance,
            incomeToDate = incomeToDate,
            expectedRemainingIncome = earnings.expectedRemainingIncomeThisMonth,
            projectedTotalIncome = projectedTotalIncome,
            projectedClosingDebitBalance = projectedClosingBalance,
            projectedBalanceLow = projectedBalanceLow,
            projectedBalanceHigh = projectedBalanceHigh,
            safeDailyCapRemaining = safeDailyCapRemaining,
            weekdayAvgSpend = weekdayAvg,
            weekendAvgSpend = weekendAvg
        )

        // 4. 3-Month & 6-Month Forward Cash-Flow & Balance Projection
        val baselineMonthlyExpense = DayBookParserAndHygiene.round2(
            when {
                recentCompleted3.isNotEmpty() -> {
                    val rec3Avg = recentCompleted3.map { m -> bankSpendByMonth[m].orEmpty().sumOf { it.debit } }.average()
                    (rec3Avg * 0.65) + (projectedTotalSpend * 0.35)
                }
                historicalMonthlySpends.isNotEmpty() -> historicalMonthlySpends.average()
                else -> projectedTotalSpend.coerceAtLeast(profile.monthlySpendBudget * 0.7)
            }
        )
        val baselineMonthlyIncome = DayBookParserAndHygiene.round2(
            when {
                earnings.avgMonthlyEarnedIncome > 0.0 -> earnings.avgMonthlyEarnedIncome
                projectedTotalIncome > 0.0 -> projectedTotalIncome
                else -> 0.0
            }
        )
        val monthlyTrendSlope = computeSpendTrendFactor(historicalMonthlySpends) // clamped [-0.04, +0.04] per month

        val horizon6 = mutableListOf<ForwardMonthProjection>()
        var runningBalance = projectedClosingBalance
        var runningLow = projectedBalanceLow
        var runningHigh = projectedBalanceHigh

        for (step in 1..6) {
            val targetYm = currentYm.plusMonths(step.toLong())
            val expenseScale = (1.0 + monthlyTrendSlope * min(step, 3)).coerceIn(0.88, 1.12)
            val mExpense = DayBookParserAndHygiene.round2(baselineMonthlyExpense * expenseScale)
            val mIncome = baselineMonthlyIncome
            val mNet = DayBookParserAndHygiene.round2(mIncome - mExpense)

            runningBalance = DayBookParserAndHygiene.round2(runningBalance + mNet)
            val stepSpread = max(mExpense * spendCv, 1_500.0)
            runningLow = DayBookParserAndHygiene.round2(runningLow + (mIncome * 0.92 - mExpense - stepSpread * 0.6))
            runningHigh = DayBookParserAndHygiene.round2(runningHigh + (mIncome * 1.05 - max(0.0, mExpense - stepSpread * 0.5)))

            val projNetWorth = DayBookParserAndHygiene.round2(runningBalance + creditCardBalance + ssf.netEquity)
            horizon6 += ForwardMonthProjection(
                monthKey = targetYm.toString(),
                monthLabel = targetYm.atDay(1).format(monthLabelFmt),
                projectedIncome = mIncome,
                projectedExpense = mExpense,
                projectedNet = mNet,
                projectedClosingBalance = runningBalance,
                projectedLowBalance = min(runningLow, runningBalance),
                projectedHighBalance = max(runningHigh, runningBalance),
                projectedNetWorth = projNetWorth
            )
        }

        val projectedSavings3m = DayBookParserAndHygiene.round2(horizon6.take(3).sumOf { it.projectedNet })
        val projectedSavings6m = DayBookParserAndHygiene.round2(horizon6.sumOf { it.projectedNet })
        val runwayMonths = if (baselineMonthlyExpense > 100.0) {
            DayBookParserAndHygiene.round2(((currentDebitBalance + cashWalletBalance.coerceAtLeast(0.0) - reservedPayables).coerceAtLeast(0.0)) / baselineMonthlyExpense)
        } else 0.0

        // 5. Category Velocity Drift (Current Month Projected vs 3-Month Historical Avg, including Cash (Wife) & Other Banks)
        val categoryDrifts = computeCategoryDrifts(
            txnsByMonth = allSpendByMonth,
            currentMonthKey = currentMonthKey,
            recentCompleted3 = recentCompleted3,
            daysElapsed = daysElapsed,
            daysInMonth = daysInMonth
        )

        val confidence = when {
            recentCompleted6.size >= 4 -> "High"
            recentCompleted6.size >= 2 -> "Medium"
            else -> "Early"
        }

        val signature = buildDataSignature(
            validDebitTxns = validDebitTxns,
            offSheetTxns = validSiddharthaTxns + validMyraTxns + validOtherBankTxns + validCashWalletTxns + validShopCreditTxns + validWifeCashTxns,
            ssf = ssf,
            profile = profile,
            today = today,
            extraCents = ((clientPayableEscrowTotal + ipoActiveHoldTotal) * 100.0).roundToInt()
        )

        val deterministicSuggestions = buildDeterministicRecommendations(
            monthEnd = monthEnd,
            earnings = earnings,
            categoryDrifts = categoryDrifts,
            upcomingBills = upcomingBills,
            projectedSavings3m = projectedSavings3m,
            runwayMonths = runwayMonths,
            ssf = ssf,
            currency = profile.currencySymbol
        )

        return CashFlowForecast(
            asOfDateIso = today.format(isoFmt),
            dataSignature = signature,
            confidenceLevel = confidence,
            historicalMonthsAnalyzed = recentCompleted6.size,
            monthEnd = monthEnd,
            horizon6Months = horizon6,
            runwayMonthsAtCurrentBurn = runwayMonths,
            projectedSavings3m = projectedSavings3m,
            projectedSavings6m = projectedSavings6m,
            earnings = earnings,
            recurringItems = recurringItems,
            categoryDrifts = categoryDrifts,
            deterministicSuggestions = deterministicSuggestions
        )
    }

    /**
     * Evaluates a "Can I afford Rs. X?" what-if scenario deterministically.
     */
    fun evaluateAffordability(
        forecast: CashFlowForecast,
        amount: Double,
        profile: SecretaryProfile
    ): String {
        val cur = profile.currencySymbol
        val newClosing = DayBookParserAndHygiene.round2(forecast.monthEnd.projectedClosingDebitBalance - amount)
        val emergencyBuffer = max(profile.monthlySpendBudget, 35_000.0)
        val bufferAfter = DayBookParserAndHygiene.round2(newClosing - emergencyBuffer)
        val newBudgetPct = if (profile.monthlySpendBudget > 0.0) {
            DayBookParserAndHygiene.round2(((forecast.monthEnd.projectedTotalSpend + amount) / profile.monthlySpendBudget) * 100.0)
        } else 0.0
        val verdict = when {
            newClosing < 0.0 -> "Not safe — would push projected month-end debit balance negative (${ExecutiveAnalyticsEngine.formatMoney(cur, newClosing)})."
            bufferAfter < 0.0 -> "Tight — leaves ${ExecutiveAnalyticsEngine.formatMoney(cur, newClosing)} at month-end, dipping ${ExecutiveAnalyticsEngine.formatMoney(cur, abs(bufferAfter))} below your ${ExecutiveAnalyticsEngine.formatMoney(cur, emergencyBuffer)} safety buffer."
            newBudgetPct > 110.0 -> "Affordable from cash buffer (${ExecutiveAnalyticsEngine.formatMoney(cur, bufferAfter)} above reserve), though it pushes monthly spend to ${newBudgetPct.toInt()}% of budget."
            else -> "Comfortably affordable — projected month-end balance stays at ${ExecutiveAnalyticsEngine.formatMoney(cur, newClosing)} (${ExecutiveAnalyticsEngine.formatMoney(cur, bufferAfter)} above reserve)."
        }
        return verdict
    }

    /**
     * Builds a compact, exact, structured text dossier for Gemini forecast synthesis.
     */
    fun buildGeminiForecastContext(
        snapshot: ExecutiveSnapshot,
        forecast: CashFlowForecast,
        profile: SecretaryProfile
    ): String {
        val cur = profile.currencySymbol
        val m = forecast.monthEnd
        val e = forecast.earnings
        return buildString {
            appendLine("=== VERIFIED LOCAL FORECAST DOSSIER (AS OF ${forecast.asOfDateIso}) ===")
            appendLine("Owner: ${profile.userName} | Currency: $cur | Monthly Budget: ${ExecutiveAnalyticsEngine.formatMoney(cur, profile.monthlySpendBudget)}")
            appendLine("Confidence: ${forecast.confidenceLevel} (${forecast.historicalMonthsAnalyzed} completed months analyzed)")
            appendLine("Live Balances: Cumulative Liquid=${ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.cumulativeLiquidBalance)} (Nabil Salary=${ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.debitBalance)}, Siddhartha=${ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.siddharthaBalance)}, Myra Nabil=${ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.myraNabilBalance)}), Credit Card=${ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.creditCardBalance)}, SSF Net Equity=${ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.ssfSummary.netEquity)}, SSF Loan Due=${ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.ssfSummary.totalDueAmount)}")
            if (snapshot.ipoActiveHoldTotal > 0.0 || snapshot.ipoAllottedPortfolioTotal > 0.0) {
                appendLine("IPO C-ASBA Holds: Active Blocked=${ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.ipoActiveHoldTotal)}, Allotted Shares=${ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.ipoAllottedPortfolioTotal)} (counted in Net Worth, not spendable cash)")
            }
            if (snapshot.clientDeals.isNotEmpty()) {
                appendLine("Client Pass-Through Deals (Namaste Travel): Party/Office Escrow Due=${ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.clientPayableEscrowTotal)} (already reserved out of Spendable Cash), Realized Personal Margin=${ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.clientNetMarginTotal)}")
            }
            if (snapshot.otherBanksBalance != 0.0 || snapshot.otherBanksMonthSpend > 0.0) {
                appendLine("Other Banks & Wallets: Net Tracked=${ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.otherBanksBalance)}, Month Spend=${ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.otherBanksMonthSpend)}")
            }
            if (snapshot.cashWalletBalance != 0.0 || snapshot.cashWalletMonthSpend > 0.0) {
                appendLine("ATM Cash Wallet (cash-in-pocket): Balance=${ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.cashWalletBalance)}, Month Cash Spend=${ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.cashWalletMonthSpend)}")
            }
            if (snapshot.unpaidShopCreditTotal > 0.0) {
                val breakdown = snapshot.unpaidShopCreditByShop.entries.take(4).joinToString(", ") { (s, v) -> "$s=${ExecutiveAnalyticsEngine.formatMoney(cur, v)}" }
                appendLine("Unpaid Shop Credit (Khata / Udharo — already reserved out of projected closing balance): Total=${ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.unpaidShopCreditTotal)} ($breakdown)")
            }
            if (snapshot.wifeCashMonthSpend > 0.0 || snapshot.wifeCash30dSpend > 0.0) {
                appendLine("Cash (Wife — non-repayable household pocket cash for commute/cigarettes; counts in habits/categories, excluded from Debit Card balance): Month=${ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.wifeCashMonthSpend)}, 30d=${ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.wifeCash30dSpend)}")
            }
            if (snapshot.selfTransfer30d > 0.0) {
                appendLine("Self Transfers Excluded (30d): ${ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.selfTransfer30d)} (excluded from burn & runway)")
            }
            appendLine()
            appendLine("[MONTH-END FORECAST: ${m.monthKey} (${m.daysElapsed}d elapsed, ${m.daysRemaining}d left)]")
            appendLine("- Spent so far: ${ExecutiveAnalyticsEngine.formatMoney(cur, m.spentToDate)}")
            appendLine("- Expected upcoming recurring bills: ${ExecutiveAnalyticsEngine.formatMoney(cur, m.expectedUpcomingBills)}")
            appendLine("- Projected total spend: ${ExecutiveAnalyticsEngine.formatMoney(cur, m.projectedTotalSpend)} (range ${ExecutiveAnalyticsEngine.formatMoney(cur, m.projectedSpendLow)} to ${ExecutiveAnalyticsEngine.formatMoney(cur, m.projectedSpendHigh)}) -> ${m.projectedBudgetPercent.toInt()}% of budget")
            appendLine("- Budget variance: ${ExecutiveAnalyticsEngine.formatSignedMoney(cur, m.budgetVariance)} (+ means under budget, - means over budget)")
            appendLine("- Safe daily spend cap for remaining days: ${ExecutiveAnalyticsEngine.formatMoney(cur, m.safeDailyCapRemaining)}/day")
            appendLine("- Weekday avg: ${ExecutiveAnalyticsEngine.formatMoney(cur, m.weekdayAvgSpend)}/day | Weekend avg: ${ExecutiveAnalyticsEngine.formatMoney(cur, m.weekendAvgSpend)}/day")
            appendLine("- Earned income so far: ${ExecutiveAnalyticsEngine.formatMoney(cur, m.incomeToDate)} | Expected remaining income: ${ExecutiveAnalyticsEngine.formatMoney(cur, m.expectedRemainingIncome)}")
            appendLine("- Projected month-end liquid balance: ${ExecutiveAnalyticsEngine.formatMoney(cur, m.projectedClosingDebitBalance)} (range ${ExecutiveAnalyticsEngine.formatMoney(cur, m.projectedBalanceLow)} to ${ExecutiveAnalyticsEngine.formatMoney(cur, m.projectedBalanceHigh)})")
            appendLine()
            appendLine("[DEBIT CARD EARNINGS & SALARY INFERENCE]")
            appendLine("- Current month: Salary=${ExecutiveAnalyticsEngine.formatMoney(cur, e.currentMonthSalary)}, Side/Other Earned=${ExecutiveAnalyticsEngine.formatMoney(cur, e.currentMonthSideIncome)}, Non-earned Credits/Loans/Transfers=${ExecutiveAnalyticsEngine.formatMoney(cur, e.currentMonthOtherCredits)}")
            appendLine("- Historical monthly avg: Salary=${ExecutiveAnalyticsEngine.formatMoney(cur, e.avgMonthlySalary)}, Side=${ExecutiveAnalyticsEngine.formatMoney(cur, e.avgMonthlySideIncome)}, Total Earned=${ExecutiveAnalyticsEngine.formatMoney(cur, e.avgMonthlyEarnedIncome)}")
            appendLine("- Income stability: ${e.incomeStabilityScore}/100 | Trend: ${String.format(Locale.US, "%+.1f%%", e.incomeTrendPercent)}")
            appendLine("- Salary received this month: ${e.salaryReceivedThisMonth}${e.expectedSalaryDayOfMonth?.let { " | Typical payday: day $it" }.orEmpty()}")
            if (e.topSources.isNotEmpty()) {
                appendLine("- Top income sources: ${e.topSources.take(4).joinToString("; ") { "${it.label}: ${ExecutiveAnalyticsEngine.formatMoney(cur, it.totalAmount)} (${it.count}x)" }}")
            }
            appendLine()
            appendLine("[3-MONTH & 6-MONTH TRAJECTORY]")
            appendLine("- Cash runway at current burn (zero income): ${String.format(Locale.US, "%.1f", forecast.runwayMonthsAtCurrentBurn)} months")
            appendLine("- Projected 3-month cumulative net savings: ${ExecutiveAnalyticsEngine.formatSignedMoney(cur, forecast.projectedSavings3m)}")
            appendLine("- Projected 6-month cumulative net savings: ${ExecutiveAnalyticsEngine.formatSignedMoney(cur, forecast.projectedSavings6m)}")
            forecast.horizon6Months.forEach { h ->
                appendLine("  * ${h.monthLabel}: In ${ExecutiveAnalyticsEngine.formatMoney(cur, h.projectedIncome)}, Out ${ExecutiveAnalyticsEngine.formatMoney(cur, h.projectedExpense)}, Net ${ExecutiveAnalyticsEngine.formatSignedMoney(cur, h.projectedNet)}, Est Bal ${ExecutiveAnalyticsEngine.formatMoney(cur, h.projectedClosingBalance)}")
            }
            if (forecast.categoryDrifts.isNotEmpty()) {
                appendLine()
                appendLine("[CATEGORY VELOCITY DRIFT VS 3-MONTH AVG]")
                forecast.categoryDrifts.take(5).forEach { d ->
                    appendLine("  * ${d.category}: Proj ${ExecutiveAnalyticsEngine.formatMoney(cur, d.currentMonthProjected)} vs 3m avg ${ExecutiveAnalyticsEngine.formatMoney(cur, d.threeMonthAverage)} (${String.format(Locale.US, "%+.0f%%", d.driftPercent)})")
                }
            }
            val upcoming = forecast.recurringItems.filter { !it.alreadyOccurredThisMonth }
            if (upcoming.isNotEmpty()) {
                appendLine()
                appendLine("[UPCOMING EXPECTED RECURRING ITEMS THIS MONTH]")
                upcoming.take(6).forEach { r ->
                    val kind = if (r.isIncome) "Income" else "Bill"
                    appendLine("  * [$kind] ${r.label} (~${ExecutiveAnalyticsEngine.formatMoney(cur, r.typicalAmount)}, typically day ${r.typicalDayOfMonth})")
                }
            }
            if (profile.financialGoals.isNotBlank()) {
                appendLine()
                appendLine("User Financial Goals: ${profile.financialGoals}")
            }
        }.trim()
    }

    /**
     * Converts deterministic forecast metrics into an instant offline [GeminiForecastReport] so UI
     * always renders a rich forecast card even before Gemini is configured or while offline.
     */
    fun buildDeterministicFallbackReport(
        forecast: CashFlowForecast,
        profile: SecretaryProfile
    ): GeminiForecastReport {
        val cur = profile.currencySymbol
        val m = forecast.monthEnd
        val e = forecast.earnings
        val headline = if (m.budgetVariance >= 0.0) {
            "On pace to finish ${ExecutiveAnalyticsEngine.formatMoney(cur, m.budgetVariance)} under budget with ${ExecutiveAnalyticsEngine.formatMoney(cur, m.projectedClosingDebitBalance)} closing cash."
        } else {
            "Projected to exceed monthly budget by ${ExecutiveAnalyticsEngine.formatMoney(cur, abs(m.budgetVariance))} (${m.projectedBudgetPercent.toInt()}% used) if current pace holds."
        }
        val topDrift = forecast.categoryDrifts.firstOrNull { it.isRising }
        val spendingDiagnosis = buildString {
            append("You have spent ${ExecutiveAnalyticsEngine.formatMoney(cur, m.spentToDate)} across ${m.daysElapsed} days")
            if (m.expectedUpcomingBills > 0.0) {
                append(" with ~${ExecutiveAnalyticsEngine.formatMoney(cur, m.expectedUpcomingBills)} in recurring bills still expected.")
            } else {
                append(".")
            }
            if (m.weekendAvgSpend > m.weekdayAvgSpend * 1.25 && m.weekendAvgSpend > 0.0) {
                append(" Weekend spending averages ${ExecutiveAnalyticsEngine.formatMoney(cur, m.weekendAvgSpend)}/day vs ${ExecutiveAnalyticsEngine.formatMoney(cur, m.weekdayAvgSpend)}/day on weekdays.")
            } else if (topDrift != null) {
                append(" ${topDrift.category} is pacing ${String.format(Locale.US, "+%.0f%%", topDrift.driftPercent)} above your 3-month norm.")
            }
        }
        val earningsDiagnosis = if (e.avgMonthlyEarnedIncome > 0.0) {
            "Debit Card credits average ${ExecutiveAnalyticsEngine.formatMoney(cur, e.avgMonthlyEarnedIncome)}/mo (${ExecutiveAnalyticsEngine.formatMoney(cur, e.avgMonthlySalary)} salary + ${ExecutiveAnalyticsEngine.formatMoney(cur, e.avgMonthlySideIncome)} side/other), stability ${e.incomeStabilityScore}/100."
        } else {
            "Not enough historical Debit Card credit entries yet to separate recurring salary from side earnings."
        }
        val m3 = forecast.horizon6Months.getOrNull(2)
        val m6 = forecast.horizon6Months.lastOrNull()
        val outlook = if (m3 != null && m6 != null) {
            "3-month balance projects to ${ExecutiveAnalyticsEngine.formatMoney(cur, m3.projectedClosingBalance)} (${ExecutiveAnalyticsEngine.formatSignedMoney(cur, forecast.projectedSavings3m)} net) and ${ExecutiveAnalyticsEngine.formatMoney(cur, m6.projectedClosingBalance)} in 6 months (${String.format(Locale.US, "%.1f", forecast.runwayMonthsAtCurrentBurn)} mo cash runway)."
        } else {
            "Sync additional monthly history to sharpen 3–6 month runway and savings bands."
        }
        val riskFlag = when {
            m.budgetVariance < 0.0 -> "Trim daily spend to ${ExecutiveAnalyticsEngine.formatMoney(cur, m.safeDailyCapRemaining)}/day for the next ${m.daysRemaining} days to hold your budget."
            topDrift != null && topDrift.driftPercent >= 25.0 -> "${topDrift.category} is trending ${String.format(Locale.US, "+%.0f%%", topDrift.driftPercent)} above its 3-month baseline."
            m.expectedUpcomingBills > 0.0 -> "Reserve ${ExecutiveAnalyticsEngine.formatMoney(cur, m.expectedUpcomingBills)} for upcoming recurring bills before discretionary purchases."
            else -> "No acute cash-flow stress detected; maintain your current daily pace."
        }
        return GeminiForecastReport(
            headline = headline,
            spendingDiagnosis = spendingDiagnosis,
            earningsDiagnosis = earningsDiagnosis,
            outlook3To6Months = outlook,
            riskFlag = riskFlag,
            recommendations = forecast.deterministicSuggestions,
            generatedAtMillis = System.currentTimeMillis(),
            modelDisplayName = "Local Forecast Engine",
            dataSignature = forecast.dataSignature,
            isAiGenerated = false
        )
    }

    private fun computeEarningsBreakdown(
        validDebitTxns: List<TransactionRecord>,
        txnsByMonth: Map<String, List<TransactionRecord>>,
        bankSpendByMonth: Map<String, List<TransactionRecord>>,
        currentMonthKey: String,
        recentCompleted6: List<String>,
        daysRemaining: Int
    ): EarningsBreakdownSummary {
        val monthKeysToShow = (recentCompleted6.takeLast(5) + currentMonthKey).distinct().sorted()
        val monthlyPoints = monthKeysToShow.map { mk ->
            val list = txnsByMonth[mk].orEmpty()
            var salary = 0.0
            var side = 0.0
            var other = 0.0
            val spent = bankSpendByMonth[mk].orEmpty().sumOf { it.debit }
            for (tx in list) {
                if (tx.credit > 0.0) {
                    when (classifyDebitCardCredit(tx)) {
                        CreditBucket.SALARY -> salary += tx.credit
                        CreditBucket.SIDE_INCOME -> side += tx.credit
                        CreditBucket.NON_EARNED_CREDIT -> other += tx.credit
                    }
                }
            }
            MonthlyEarningsPoint(
                monthKey = mk,
                salary = DayBookParserAndHygiene.round2(salary),
                sideIncome = DayBookParserAndHygiene.round2(side),
                otherCredits = DayBookParserAndHygiene.round2(other),
                totalSpent = DayBookParserAndHygiene.round2(spent)
            )
        }

        val currentPoint = monthlyPoints.firstOrNull { it.monthKey == currentMonthKey }
        val completedPoints = monthlyPoints.filter { it.monthKey < currentMonthKey && it.earnedIncome > 0.0 }

        val avgSalary = DayBookParserAndHygiene.round2(
            if (completedPoints.isNotEmpty()) completedPoints.map { it.salary }.average()
            else currentPoint?.salary ?: 0.0
        )
        val avgSide = DayBookParserAndHygiene.round2(
            if (completedPoints.isNotEmpty()) completedPoints.map { it.sideIncome }.average()
            else currentPoint?.sideIncome ?: 0.0
        )
        val avgEarned = DayBookParserAndHygiene.round2(avgSalary + avgSide)

        val earnedSeries = completedPoints.map { it.earnedIncome }
        val stabilityScore = if (earnedSeries.size >= 2) {
            val cv = computeCv(earnedSeries)
            ((1.0 - cv.coerceIn(0.0, 0.85)) * 100.0).roundToInt().coerceIn(15, 100)
        } else if (avgEarned > 0.0) 70 else 0

        val incomeTrendPct = if (completedPoints.size >= 4) {
            val half = completedPoints.size / 2
            val olderAvg = completedPoints.take(half).map { it.earnedIncome }.average()
            val newerAvg = completedPoints.drop(half).map { it.earnedIncome }.average()
            if (olderAvg > 100.0) DayBookParserAndHygiene.round2(((newerAvg - olderAvg) / olderAvg) * 100.0) else 0.0
        } else 0.0

        // Typical payday from historical salary credits
        val salaryDays = validDebitTxns
            .filter { it.credit > 0.0 && classifyDebitCardCredit(it) == CreditBucket.SALARY }
            .mapNotNull { parseIsoDate(it.dateIso)?.dayOfMonth }
        val expectedSalaryDay = if (salaryDays.isNotEmpty()) medianInt(salaryDays) else null
        val salaryReceivedThisMonth = (currentPoint?.salary ?: 0.0) > 0.0

        val expectedRemSalary = if (!salaryReceivedThisMonth && avgSalary > 0.0 && daysRemaining > 0) {
            avgSalary
        } else 0.0
        val currentSide = currentPoint?.sideIncome ?: 0.0
        val expectedRemSide = if (avgSide > currentSide && daysRemaining >= 5) {
            DayBookParserAndHygiene.round2((avgSide - currentSide) * 0.5)
        } else 0.0
        val expectedRemainingIncome = DayBookParserAndHygiene.round2(expectedRemSalary + expectedRemSide)

        // Top earned income sources across last 6 months
        val sourceCutoff = monthKeysToShow.firstOrNull() ?: currentMonthKey
        val sourceMap = LinkedHashMap<String, Triple<Double, Int, Boolean>>()
        validDebitTxns
            .filter { it.credit > 0.0 && it.dateIso.substring(0, 7) >= sourceCutoff }
            .forEach { tx ->
                val bucket = classifyDebitCardCredit(tx)
                if (bucket == CreditBucket.NON_EARNED_CREDIT) return@forEach
                val label = normalizePayeeLabel(tx.normalizedDescription.ifBlank { tx.description })
                    .ifBlank { if (bucket == CreditBucket.SALARY) "Salary Credit" else "Other Income" }
                val prev = sourceMap[label]
                sourceMap[label] = if (prev == null) {
                    Triple(tx.credit, 1, bucket == CreditBucket.SALARY)
                } else {
                    Triple(prev.first + tx.credit, prev.second + 1, prev.third || bucket == CreditBucket.SALARY)
                }
            }

        val topSources = sourceMap.entries
            .sortedByDescending { it.value.first }
            .take(5)
            .map { (label, data) ->
                IncomeSourceSummary(
                    label = label,
                    totalAmount = DayBookParserAndHygiene.round2(data.first),
                    count = data.second,
                    isSalary = data.third
                )
            }

        return EarningsBreakdownSummary(
            currentMonthSalary = currentPoint?.salary ?: 0.0,
            currentMonthSideIncome = currentPoint?.sideIncome ?: 0.0,
            currentMonthOtherCredits = currentPoint?.otherCredits ?: 0.0,
            avgMonthlySalary = avgSalary,
            avgMonthlySideIncome = avgSide,
            avgMonthlyEarnedIncome = avgEarned,
            incomeStabilityScore = stabilityScore,
            incomeTrendPercent = incomeTrendPct,
            salaryReceivedThisMonth = salaryReceivedThisMonth,
            expectedSalaryDayOfMonth = expectedSalaryDay,
            expectedRemainingIncomeThisMonth = expectedRemainingIncome,
            monthlyHistory = monthlyPoints,
            topSources = topSources
        )
    }

    private fun classifyDebitCardCredit(tx: TransactionRecord): CreditBucket {
        val desc = "${tx.normalizedDescription} ${tx.description}".lowercase(Locale.US)
        val cat = tx.category.lowercase(Locale.US)

        if (nonEarnedCreditKeywords.any { desc.contains(it) }) {
            return CreditBucket.NON_EARNED_CREDIT
        }
        if (cat.contains("transfer") || cat.contains("loan") || cat.contains("investment")) {
            if (salaryKeywords.none { desc.contains(it) } && sideIncomeKeywords.none { desc.contains(it) }) {
                return CreditBucket.NON_EARNED_CREDIT
            }
        }
        if (salaryKeywords.any { desc.contains(it) }) {
            return CreditBucket.SALARY
        }
        if (sideIncomeKeywords.any { desc.contains(it) }) {
            return CreditBucket.SIDE_INCOME
        }
        if (cat.contains("salary") || cat.contains("income")) {
            // Large regular income marked Salary & Income without side keywords counts as Salary
            return if (tx.credit >= 15_000.0) CreditBucket.SALARY else CreditBucket.SIDE_INCOME
        }
        return CreditBucket.SIDE_INCOME
    }

    private fun detectRecurringCashFlows(
        validDebitTxns: List<TransactionRecord>,
        consumptionBankTxns: List<TransactionRecord>,
        currentMonthKey: String,
        today: LocalDate
    ): List<RecurringCashFlowItem> {
        val cutoffDate = today.minusMonths(6).withDayOfMonth(1).format(isoFmt)
        val recentIncomeTxns = validDebitTxns.filter { it.dateIso >= cutoffDate && it.credit > 0.0 && it.debit <= 0.0 }
        val recentBillTxns = consumptionBankTxns.filter { it.dateIso >= cutoffDate && it.debit > 0.0 }
        val recentTxns = recentIncomeTxns + recentBillTxns

        data class Candidate(
            val label: String,
            val category: String,
            val isIncome: Boolean,
            val monthKey: String,
            val dayOfMonth: Int,
            val amount: Double
        )

        val candidates = recentTxns.mapNotNull { tx ->
            val date = parseIsoDate(tx.dateIso) ?: return@mapNotNull null
            val isIncome = tx.credit > 0.0 && tx.debit <= 0.0
            val amount = if (isIncome) tx.credit else tx.debit
            if (amount < 200.0) return@mapNotNull null
            if (isIncome && classifyDebitCardCredit(tx) == CreditBucket.NON_EARNED_CREDIT) return@mapNotNull null
            val label = normalizePayeeLabel(tx.normalizedDescription.ifBlank { tx.description })
            if (label.length < 3) return@mapNotNull null
            Candidate(
                label = label,
                category = tx.category.ifBlank { "Other" },
                isIncome = isIncome,
                monthKey = tx.dateIso.substring(0, 7),
                dayOfMonth = date.dayOfMonth,
                amount = amount
            )
        }

        val grouped = candidates.groupBy { "${if (it.isIncome) "IN" else "OUT"}|${it.label.lowercase(Locale.US)}" }
        val result = mutableListOf<RecurringCashFlowItem>()

        for ((_, rows) in grouped) {
            val distinctMonths = rows.map { it.monthKey }.distinct()
            if (distinctMonths.size < 2) continue
            val amounts = rows.map { it.amount }
            val medianAmt = medianDouble(amounts)
            if (medianAmt <= 0.0) continue
            // Recurring bills/salary should have reasonably consistent amounts (not random grocery totals)
            val consistentCount = amounts.count { abs(it - medianAmt) / medianAmt <= 0.40 }
            if (consistentCount < 2) continue
            // Avoid daily coffee/habit purchases showing up as monthly fixed bills (avg <= 2 entries/month)
            if (!rows.first().isIncome && rows.size.toDouble() / distinctMonths.size.toDouble() > 2.2) continue

            val occurredThisMonth = rows.any { it.monthKey == currentMonthKey }
            val typicalDay = medianInt(rows.map { it.dayOfMonth })
            result += RecurringCashFlowItem(
                label = rows.last().label,
                category = rows.last().category,
                isIncome = rows.first().isIncome,
                typicalAmount = DayBookParserAndHygiene.round2(medianAmt),
                typicalDayOfMonth = typicalDay,
                monthsSeen = distinctMonths.size,
                alreadyOccurredThisMonth = occurredThisMonth
            )
        }

        return result.sortedWith(
            compareBy<RecurringCashFlowItem> { it.alreadyOccurredThisMonth }
                .thenBy { it.isIncome }
                .thenByDescending { it.typicalAmount }
        ).take(10)
    }

    private fun computeCategoryDrifts(
        txnsByMonth: Map<String, List<TransactionRecord>>,
        currentMonthKey: String,
        recentCompleted3: List<String>,
        daysElapsed: Int,
        daysInMonth: Int
    ): List<CategoryDriftItem> {
        if (recentCompleted3.isEmpty()) return emptyList()
        val scaleToFullMonth = (daysInMonth.toDouble() / daysElapsed.coerceAtLeast(1).toDouble()).coerceAtMost(4.0)

        val currentByCat = mutableMapOf<String, Double>()
        txnsByMonth[currentMonthKey].orEmpty().forEach { tx ->
            if (tx.debit <= 0.0) return@forEach
            tx.effectiveDebitParts().forEach { part ->
                val cat = part.category.ifBlank { "Uncategorized" }
                currentByCat[cat] = (currentByCat[cat] ?: 0.0) + part.amount
            }
        }

        val histByCat = mutableMapOf<String, Double>()
        recentCompleted3.forEach { mk ->
            txnsByMonth[mk].orEmpty().forEach { tx ->
                if (tx.debit <= 0.0) return@forEach
                tx.effectiveDebitParts().forEach { part ->
                    val cat = part.category.ifBlank { "Uncategorized" }
                    histByCat[cat] = (histByCat[cat] ?: 0.0) + part.amount
                }
            }
        }

        val divisor = recentCompleted3.size.toDouble()
        val allCats = (currentByCat.keys + histByCat.keys)
            .filterNot { it.equals("Transfers", ignoreCase = true) || it.equals("Salary & Income", ignoreCase = true) }

        return allCats.mapNotNull { cat ->
            val avg3m = DayBookParserAndHygiene.round2((histByCat[cat] ?: 0.0) / divisor)
            val currProj = DayBookParserAndHygiene.round2((currentByCat[cat] ?: 0.0) * scaleToFullMonth)
            if (avg3m < 500.0 && currProj < 1_000.0) return@mapNotNull null
            if (avg3m <= 0.0) return@mapNotNull null
            val driftPct = DayBookParserAndHygiene.round2(((currProj - avg3m) / avg3m) * 100.0)
            if (abs(driftPct) < 12.0) return@mapNotNull null
            CategoryDriftItem(
                category = cat,
                currentMonthProjected = currProj,
                threeMonthAverage = avg3m,
                driftPercent = driftPct,
                isRising = driftPct > 0.0
            )
        }.sortedByDescending { abs(it.driftPercent) }.take(6)
    }

    private fun buildDeterministicRecommendations(
        monthEnd: MonthEndForecast,
        earnings: EarningsBreakdownSummary,
        categoryDrifts: List<CategoryDriftItem>,
        upcomingBills: List<RecurringCashFlowItem>,
        projectedSavings3m: Double,
        runwayMonths: Double,
        ssf: SsfSummary,
        currency: String
    ): List<ForecastRecommendation> {
        val list = mutableListOf<ForecastRecommendation>()

        if (monthEnd.budgetVariance < 0.0 && monthEnd.daysRemaining > 0) {
            list += ForecastRecommendation(
                title = "Reset daily cap to protect monthly budget",
                detail = "Keep variable spending under ${ExecutiveAnalyticsEngine.formatMoney(currency, monthEnd.safeDailyCapRemaining)}/day for the next ${monthEnd.daysRemaining} days to erase the projected ${ExecutiveAnalyticsEngine.formatMoney(currency, abs(monthEnd.budgetVariance))} overrun.",
                impactLabel = "Saves ${ExecutiveAnalyticsEngine.formatMoney(currency, abs(monthEnd.budgetVariance))}",
                priority = "HIGH",
                category = "Budget"
            )
        } else if (monthEnd.budgetVariance >= 1_500.0) {
            list += ForecastRecommendation(
                title = "Lock in your projected budget surplus",
                detail = "You are pacing ${ExecutiveAnalyticsEngine.formatMoney(currency, monthEnd.budgetVariance)} below budget. Earmark this surplus toward reserves or your SSF Special Loan.",
                impactLabel = "+${ExecutiveAnalyticsEngine.formatMoney(currency, monthEnd.budgetVariance)} surplus",
                priority = "POSITIVE",
                category = "Savings"
            )
        }

        val topRising = categoryDrifts.firstOrNull { it.isRising }
        if (topRising != null) {
            val delta = DayBookParserAndHygiene.round2(topRising.currentMonthProjected - topRising.threeMonthAverage)
            list += ForecastRecommendation(
                title = "${topRising.category} pacing ${String.format(Locale.US, "+%.0f%%", topRising.driftPercent)} vs 3m norm",
                detail = "Projected at ${ExecutiveAnalyticsEngine.formatMoney(currency, topRising.currentMonthProjected)} vs your ${ExecutiveAnalyticsEngine.formatMoney(currency, topRising.threeMonthAverage)} monthly average. Trimming back to baseline recovers ${ExecutiveAnalyticsEngine.formatMoney(currency, delta)} this month.",
                impactLabel = "Recover ${ExecutiveAnalyticsEngine.formatMoney(currency, delta)}",
                priority = "HIGH",
                category = topRising.category
            )
        }

        if (upcomingBills.isNotEmpty()) {
            val topBillNames = upcomingBills.take(2).joinToString(" & ") { it.label }
            list += ForecastRecommendation(
                title = "Ring-fence upcoming recurring bills",
                detail = "${upcomingBills.size} recurring outflow${if (upcomingBills.size == 1) "" else "s"} ($topBillNames) totaling ~${ExecutiveAnalyticsEngine.formatMoney(currency, monthEnd.expectedUpcomingBills)} typically clear before month-end.",
                impactLabel = "${ExecutiveAnalyticsEngine.formatMoney(currency, monthEnd.expectedUpcomingBills)} due",
                priority = "MEDIUM",
                category = "Recurring"
            )
        }

        if (earnings.avgMonthlySideIncome > 0.0 && earnings.avgMonthlyEarnedIncome > 0.0) {
            val sideShare = ((earnings.avgMonthlySideIncome / earnings.avgMonthlyEarnedIncome) * 100.0).roundToInt()
            list += ForecastRecommendation(
                title = "Side income adds $sideShare% of monthly earnings",
                detail = "Debit Card credits show ~${ExecutiveAnalyticsEngine.formatMoney(currency, earnings.avgMonthlySideIncome)}/mo beyond salary. Routing half into reserves or SSF accelerates net-worth growth without touching core salary.",
                impactLabel = "${ExecutiveAnalyticsEngine.formatMoney(currency, earnings.avgMonthlySideIncome)}/mo",
                priority = "POSITIVE",
                category = "Earnings"
            )
        } else if (ssf.totalDueAmount > 0.0 && projectedSavings3m > 20_000.0) {
            list += ForecastRecommendation(
                title = "Channel 3-month surplus into SSF loan",
                detail = "Projected 3-month net savings of ${ExecutiveAnalyticsEngine.formatMoney(currency, projectedSavings3m)} with ${String.format(Locale.US, "%.1f", runwayMonths)} months of cash runway gives room for a 0%-fee lump-sum reduction.",
                impactLabel = "Cut loan interest",
                priority = "MEDIUM",
                category = "SSF"
            )
        }

        return list.take(4)
    }

    private fun buildDataSignature(
        validDebitTxns: List<TransactionRecord>,
        offSheetTxns: List<TransactionRecord>,
        ssf: SsfSummary,
        profile: SecretaryProfile,
        today: LocalDate,
        extraCents: Int = 0
    ): String {
        val last = validDebitTxns.lastOrNull()
        val sumDebit = validDebitTxns.sumOf { it.debit }.roundToInt()
        val sumCredit = validDebitTxns.sumOf { it.credit }.roundToInt()
        val offDebit = offSheetTxns.sumOf { it.debit }.roundToInt()
        val offCredit = offSheetTxns.sumOf { it.credit }.roundToInt()
        return "${today.format(isoFmt)}|${validDebitTxns.size}|${last?.dateIso}|$sumDebit|$sumCredit|${offSheetTxns.size}|$offDebit|$offCredit|$extraCents|${profile.monthlySpendBudget.roundToInt()}|${ssf.totalDueAmount.roundToInt()}"
    }

    private fun normalizePayeeLabel(raw: String): String {
        val cleaned = raw
            .replace(Regex("\\b\\d{3,}\\b"), " ")
            .replace(Regex("[^A-Za-z0-9 &/'-]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        val words = cleaned.split(' ').filter { it.isNotBlank() }
        return words.take(3).joinToString(" ").trim()
    }

    private fun isWeekend(dayOfWeek: DayOfWeek): Boolean =
        dayOfWeek == DayOfWeek.SATURDAY || dayOfWeek == DayOfWeek.SUNDAY

    private fun parseIsoDate(iso: String): LocalDate? =
        runCatching { LocalDate.parse(iso, isoFmt) }.getOrNull()

    private fun computeCv(values: List<Double>): Double {
        if (values.size < 2) return 0.14
        val mean = values.average()
        if (mean <= 1.0) return 0.14
        val variance = values.sumOf { (it - mean) * (it - mean) } / values.size.toDouble()
        return sqrt(variance) / mean
    }

    private fun computeSpendTrendFactor(monthlySpends: List<Double>): Double {
        if (monthlySpends.size < 4) return 0.0
        val half = monthlySpends.size / 2
        val older = monthlySpends.take(half).average()
        val newer = monthlySpends.drop(half).average()
        if (older <= 100.0) return 0.0
        val rawMonthlyStep = ((newer - older) / older) / half.toDouble()
        return rawMonthlyStep.coerceIn(-0.04, 0.04)
    }

    /**
     * Winsorized daily average that caps extreme one-off lump-sum outlier days (e.g., an occasional
     * Rs. 62,000 one-time transfer or medical event) at the 90th percentile of active spend days
     * (floored at 3x median active day) so recurring forward daily pace stays realistic.
     */
    internal fun winsorizedDailyMean(values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        val active = values.filter { it > 0.0 }.sorted()
        if (active.size < 6) return values.average()
        val p90Idx = ((active.size - 1) * 0.90).toInt().coerceIn(0, active.lastIndex)
        val p90 = active[p90Idx]
        val med = medianDouble(active)
        val cap = max(p90, med * 3.0).coerceAtLeast(1_500.0)
        return values.map { min(it, cap) }.average()
    }

    private fun medianDouble(values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
    }

    private fun medianInt(values: List<Int>): Int {
        if (values.isEmpty()) return 1
        val sorted = values.sorted()
        return sorted[sorted.size / 2]
    }
}
