package com.personalsecretary.app.data

import kotlinx.serialization.Serializable

@Serializable
enum class AccountType {
    DEBIT,
    CREDIT,
    SIDDHARTHA,
    MYRA_NABIL,
    OTHER_BANK,
    WIFE_CASH,
    CASH_WALLET,
    SHOP_CREDIT
}

fun AccountType.displayLabel(fundingSource: String = ""): String = when (this) {
    AccountType.DEBIT -> "Debit Card"
    AccountType.CREDIT -> "Credit Card"
    AccountType.SIDDHARTHA -> "Siddhartha Bank"
    AccountType.MYRA_NABIL -> "Myra (Nabil)"
    AccountType.OTHER_BANK -> fundingSource.trim().ifBlank { "Other Bank" }
    AccountType.WIFE_CASH -> fundingSource.trim().ifBlank { "Cash (Wife)" }
    AccountType.CASH_WALLET -> fundingSource.trim().ifBlank { "Cash Wallet" }
    AccountType.SHOP_CREDIT -> fundingSource.trim().ifBlank { "Shop Credit" }
}

fun AccountType.sheetTabNameOrNull(): String? = when (this) {
    AccountType.DEBIT -> "Debit Card"
    AccountType.CREDIT -> "Credit Card"
    AccountType.SIDDHARTHA -> "Siddhartha Bank"
    AccountType.MYRA_NABIL -> "Myra (Nabil)"
    else -> null
}

@Serializable
data class IpoHoldRecord(
    val id: String,
    val companyName: String,
    val appliedDateIso: String,
    val holdAmount: Double,
    val feeAmount: Double = 5.0,
    val accountType: AccountType = AccountType.DEBIT,
    val sourceTxFingerprint: String = "",
    val status: String = "ACTIVE", // ACTIVE, ALLOTTED, RELEASED
    val resolvedDateIso: String = "",
    val notes: String = ""
) {
    val isActive: Boolean get() = status.equals("ACTIVE", ignoreCase = true)
    val isAllotted: Boolean get() = status.equals("ALLOTTED", ignoreCase = true)
    val isReleased: Boolean get() = status.equals("RELEASED", ignoreCase = true)
}

@Serializable
data class ClientDealRecord(
    val id: String,
    val clientName: String,
    val partyName: String = "Namaste Travel Pvt Ltd",
    val createdDateIso: String,
    val clientReceived: Double = 0.0,
    val expectedPartyPayable: Double = 0.0,
    val expectedOfficeShare: Double = 0.0,
    val actualPartyPaid: Double = 0.0,
    val actualOfficePaid: Double = 0.0,
    val status: String = "OPEN", // OPEN, SETTLED
    val notes: String = ""
) {
    val isOpen: Boolean get() = status.equals("OPEN", ignoreCase = true)
    val totalExpectedRemittance: Double get() = expectedPartyPayable + expectedOfficeShare
    val totalActualRemittance: Double get() = actualPartyPaid + actualOfficePaid
    val payableRemaining: Double
        get() = if (!isOpen) 0.0 else (totalExpectedRemittance - totalActualRemittance).coerceAtLeast(0.0)
    val projectedNetMargin: Double
        get() = clientReceived - maxOf(totalExpectedRemittance, totalActualRemittance)
    val realizedNetMargin: Double
        get() = if (isOpen && totalActualRemittance <= 0.0) {
            projectedNetMargin
        } else {
            clientReceived - totalActualRemittance
        }
}

@Serializable
data class TransactionSplitItem(
    val label: String = "",
    val category: String = "Other",
    val amount: Double = 0.0
)

@Serializable
data class TransactionRecord(
    val id: String,
    val accountType: AccountType,
    val dateIso: String,
    val rawDate: String,
    val description: String,
    val normalizedDescription: String,
    val debit: Double,
    val credit: Double,
    val balance: Double,
    val category: String,
    val autoCategorized: Boolean = false,
    val isBalanceAnomaly: Boolean = false,
    val balanceDiff: Double = 0.0,
    val splits: List<TransactionSplitItem> = emptyList(),
    val fundingSource: String = "",
    val settledByTxId: String = "",
    val dealId: String = "",
    val dealRole: String = ""
) {
    val hasSplits: Boolean
        get() = splits.isNotEmpty()

    val isUnpaidShopCredit: Boolean
        get() = accountType == AccountType.SHOP_CREDIT && debit > 0.0 && settledByTxId.isBlank()

    val isClientPassThrough: Boolean
        get() = dealId.isNotBlank() || dealRole.isNotBlank()

    fun fingerprintKey(): String =
        "${accountType.name}|$dateIso|${Math.round(debit * 100.0)}|${Math.round(credit * 100.0)}|${Math.round(balance * 100.0)}"

    fun matchesCategory(targetCategory: String): Boolean =
        category.equals(targetCategory, ignoreCase = true) ||
            splits.any { it.category.equals(targetCategory, ignoreCase = true) }

    fun effectiveDebitParts(): List<TransactionSplitItem> {
        if (debit <= 0.0) return emptyList()
        val cleanSplits = splits.filter { it.amount > 0.0 }
        if (cleanSplits.isEmpty()) {
            return listOf(
                TransactionSplitItem(
                    label = normalizedDescription.ifBlank { description },
                    category = category.ifBlank { "Uncategorized" },
                    amount = debit
                )
            )
        }
        val allocated = cleanSplits.sumOf { it.amount }
        val remainder = DayBookParserAndHygiene.round2(debit - allocated)
        return if (remainder >= 0.01) {
            val remainderCategory = if (category.isBlank() || category.equals("Split", ignoreCase = true)) {
                cleanSplits
                    .groupBy { it.category.ifBlank { "Other" } }
                    .maxByOrNull { (_, items) -> items.sumOf { it.amount } }
                    ?.key ?: "Other"
            } else {
                category
            }
            cleanSplits + TransactionSplitItem(
                label = "${normalizedDescription.ifBlank { description }.ifBlank { "Bulk purchase" }} (remainder)",
                category = remainderCategory,
                amount = remainder
            )
        } else {
            cleanSplits
        }
    }
}

@Serializable
data class SsfSummary(
    val refundableAmount: Double = 0.0,
    val contributedMonths: Int = 0,
    val pensionAmount: Double = 0.0,
    val retirementAmount: Double = 0.0,
    val interestAmount: Double = 0.0,
    val accruedInterest: Double = 0.0,
    val loanAppliedPeriod: Int = 0,
    val duePrincipal: Double = 0.0,
    val accountInterest: Double = 0.0,
    val totalDueAmount: Double = 0.0,
    val netEquity: Double = 0.0,
    val netEquityWithAccrued: Double = 0.0,
    val interestSpread: Double = 0.0,
    val refErrorDetected: Boolean = false
)

@Serializable
data class EarningEntry(
    val monthLabel: String,
    val source: String,
    val amount: Double
)

@Serializable
data class AbbreviationRule(
    val abbreviation: String,
    val fullWord: String
)

@Serializable
data class BalanceAnomaly(
    val dateIso: String,
    val description: String,
    val expectedBalance: Double,
    val actualBalance: Double,
    val difference: Double
)

@Serializable
data class FinancialHygieneReport(
    val rawDebitRows: Int = 0,
    val uniqueDebitRows: Int = 0,
    val duplicatesRemoved: Int = 0,
    val autoCategorizedCount: Int = 0,
    val balanceAnomalies: List<BalanceAnomaly> = emptyList(),
    val ssfRefErrorFixedLocally: Boolean = false,
    val lastSyncedLabel: String = "Not synced yet"
)

@Serializable
enum class ChatRole {
    USER,
    ASSISTANT
}

@Serializable
data class ChatMessage(
    val id: String,
    val role: ChatRole,
    val content: String,
    val timestampMillis: Long = System.currentTimeMillis(),
    val engineTag: String = "Deterministic Consultant",
    val tokensPerSec: Float? = null
)

@Serializable
data class SecretaryProfile(
    val userName: String = "Owner",
    val secretaryName: String = "Clara",
    val currencySymbol: String = "Rs.",
    val monthlySpendBudget: Double = 60000.0,
    val financialGoals: String = "Control discretionary spending, maintain healthy cash runway, and track long-term savings vs. loans.",
    val customDossierNotes: String = "",
    val spreadsheetId: String = "",
    val appsScriptUrl: String = "",
    val autoSyncDayBook: Boolean = true,
    val ssfLoanAnnualRatePct: Double = 4.70,
    val ssfSavingsReturnRatePct: Double = 3.20,
    val ssfTargetMonths: Int = 24,
    val ssfPlannedLumpSum: Double = 0.0,
    val modelPath: String = "",
    val preferGpuBackend: Boolean = true,
    val autoLoadModelOnStart: Boolean = true,
    val advisorBrainMode: String = "AUTO",
    val geminiApiKey: String = "",
    val geminiModelName: String = "gemini-2.5-flash",
    val openAiBaseUrl: String = "https://openrouter.ai/api/v1",
    val openAiApiKey: String = "",
    val openAiModelName: String = "google/gemini-2.5-flash",
    val githubRepo: String = "Siroj-ai/clara-finance",
    val githubToken: String = "",
    val autoCheckUpdates: Boolean = true
)

data class MonthlyCashFlow(
    val monthKey: String,
    val income: Double,
    val expense: Double
) {
    val net: Double get() = income - expense
}

data class CategorySpend(
    val category: String,
    val amount: Double,
    val count: Int,
    val sharePercent: Double
)

enum class DailySpendStatus(val label: String) {
    NO_SPEND("Zero Spend"),
    UNDER_BUDGET("On Track"),
    WATCH("Watch Pace"),
    OVER_BUDGET("Over Cap")
}

data class DailyExpenseSummary(
    val dateIso: String,
    val dayShortLabel: String,
    val totalSpend: Double,
    val totalIncome: Double,
    val txCount: Int,
    val topCategory: String = "",
    val tobaccoAlcoholSpend: Double = 0.0,
    val uncategorizedCount: Int = 0,
    val status: DailySpendStatus = DailySpendStatus.NO_SPEND,
    val advice: String = "",
    val transactions: List<TransactionRecord> = emptyList()
)

enum class InsightSeverity {
    POSITIVE,
    INFO,
    CAUTION
}

enum class InsightDomain {
    FINANCIAL,
    HABITS
}

data class ExecutiveInsight(
    val id: String,
    val domain: InsightDomain,
    val severity: InsightSeverity,
    val title: String,
    val detail: String,
    val recommendation: String
)

data class SsfPayoffScenario(
    val label: String,
    val months: Int,
    val monthlyPayment: Double,
    val totalFutureInterest: Double,
    val totalCashOutlay: Double,
    val interestSavedVs36m: Double,
    val payoffDateLabel: String,
    val affordabilityLabel: String
)

data class SsfLoanPayoffPlan(
    val annualLoanRatePct: Double,
    val annualSavingsReturnPct: Double,
    val netBorrowingSpreadPct: Double,
    val penalRatePct: Double,
    val duePrincipal: Double,
    val currentAccruedInterest: Double,
    val totalDueNow: Double,
    val appliedLumpSum: Double,
    val remainingPrincipalAfterLumpSum: Double,
    val dailyInterestNow: Double,
    val dailyInterestAfterLumpSum: Double,
    val monthlyInterestNow: Double,
    val nextAshadEndIso: String,
    val daysToAshadEnd: Int,
    val monthsToAshadEnd: Int,
    val projectedInterestByAshadEnd: Double,
    val monthlyInterestOnlyForAshad: Double,
    val selectedTargetMonths: Int,
    val selectedScenario: SsfPayoffScenario,
    val scenarios: List<SsfPayoffScenario>,
    val recommendedLumpSum: Double,
    val recommendedMonthlyPayment: Double,
    val recommendedMonths: Int,
    val claraHeadline: String,
    val claraTips: List<String>
)

data class MonthlyEarningsPoint(
    val monthKey: String,
    val salary: Double,
    val sideIncome: Double,
    val otherCredits: Double,
    val totalSpent: Double
) {
    val earnedIncome: Double get() = salary + sideIncome
    val netEarnedSavings: Double get() = earnedIncome - totalSpent
}

data class IncomeSourceSummary(
    val label: String,
    val totalAmount: Double,
    val count: Int,
    val isSalary: Boolean
)

data class EarningsBreakdownSummary(
    val currentMonthSalary: Double = 0.0,
    val currentMonthSideIncome: Double = 0.0,
    val currentMonthOtherCredits: Double = 0.0,
    val avgMonthlySalary: Double = 0.0,
    val avgMonthlySideIncome: Double = 0.0,
    val avgMonthlyEarnedIncome: Double = 0.0,
    val incomeStabilityScore: Int = 0,
    val incomeTrendPercent: Double = 0.0,
    val salaryReceivedThisMonth: Boolean = false,
    val expectedSalaryDayOfMonth: Int? = null,
    val expectedRemainingIncomeThisMonth: Double = 0.0,
    val monthlyHistory: List<MonthlyEarningsPoint> = emptyList(),
    val topSources: List<IncomeSourceSummary> = emptyList()
)

data class RecurringCashFlowItem(
    val label: String,
    val category: String,
    val isIncome: Boolean,
    val typicalAmount: Double,
    val typicalDayOfMonth: Int,
    val monthsSeen: Int,
    val alreadyOccurredThisMonth: Boolean
)

data class CategoryDriftItem(
    val category: String,
    val currentMonthProjected: Double,
    val threeMonthAverage: Double,
    val driftPercent: Double,
    val isRising: Boolean
)

data class MonthEndForecast(
    val monthKey: String = "",
    val daysElapsed: Int = 1,
    val daysRemaining: Int = 0,
    val spentToDate: Double = 0.0,
    val projectedVariableRemaining: Double = 0.0,
    val expectedUpcomingBills: Double = 0.0,
    val projectedTotalSpend: Double = 0.0,
    val projectedSpendLow: Double = 0.0,
    val projectedSpendHigh: Double = 0.0,
    val projectedBudgetPercent: Double = 0.0,
    val budgetVariance: Double = 0.0,
    val incomeToDate: Double = 0.0,
    val expectedRemainingIncome: Double = 0.0,
    val projectedTotalIncome: Double = 0.0,
    val projectedClosingDebitBalance: Double = 0.0,
    val projectedBalanceLow: Double = 0.0,
    val projectedBalanceHigh: Double = 0.0,
    val safeDailyCapRemaining: Double = 0.0,
    val weekdayAvgSpend: Double = 0.0,
    val weekendAvgSpend: Double = 0.0
)

data class ForwardMonthProjection(
    val monthKey: String,
    val monthLabel: String,
    val projectedIncome: Double,
    val projectedExpense: Double,
    val projectedNet: Double,
    val projectedClosingBalance: Double,
    val projectedLowBalance: Double,
    val projectedHighBalance: Double,
    val projectedNetWorth: Double
)

@Serializable
data class ForecastRecommendation(
    val title: String,
    val detail: String,
    val impactLabel: String = "",
    val priority: String = "MEDIUM", // HIGH, MEDIUM, POSITIVE
    val category: String = "General"
)

@Serializable
data class GeminiForecastReport(
    val headline: String = "",
    val spendingDiagnosis: String = "",
    val earningsDiagnosis: String = "",
    val outlook3To6Months: String = "",
    val riskFlag: String = "",
    val recommendations: List<ForecastRecommendation> = emptyList(),
    val generatedAtMillis: Long = 0L,
    val modelDisplayName: String = "",
    val dataSignature: String = "",
    val isAiGenerated: Boolean = false
)

data class CashFlowForecast(
    val asOfDateIso: String = "",
    val dataSignature: String = "",
    val confidenceLevel: String = "Early",
    val historicalMonthsAnalyzed: Int = 0,
    val monthEnd: MonthEndForecast = MonthEndForecast(),
    val horizon6Months: List<ForwardMonthProjection> = emptyList(),
    val runwayMonthsAtCurrentBurn: Double = 0.0,
    val projectedSavings3m: Double = 0.0,
    val projectedSavings6m: Double = 0.0,
    val earnings: EarningsBreakdownSummary = EarningsBreakdownSummary(),
    val recurringItems: List<RecurringCashFlowItem> = emptyList(),
    val categoryDrifts: List<CategoryDriftItem> = emptyList(),
    val deterministicSuggestions: List<ForecastRecommendation> = emptyList()
)

data class ExecutiveSnapshot(
    val debitBalance: Double = 0.0,
    val creditCardBalance: Double = 0.0,
    val ssfSummary: SsfSummary = SsfSummary(),
    val ssfPayoffPlan: SsfLoanPayoffPlan? = null,
    val earningsTotal: Double = 0.0,
    val earningsMonthLabel: String = "",
    val netWorthEstimate: Double = 0.0,
    val currentMonthKey: String = "",
    val currentMonthIncome: Double = 0.0,
    val currentMonthExpense: Double = 0.0,
    val last30DaysIncome: Double = 0.0,
    val last30DaysExpense: Double = 0.0,
    val dailyBurnRate30d: Double = 0.0,
    val dailyBudgetAllowance: Double = 0.0,
    val remainingSafeDailyCap: Double = 0.0,
    val avgDailySpend7d: Double = 0.0,
    val todaySpend: Double = 0.0,
    val yesterdaySpend: Double = 0.0,
    val dailyExpenses14d: List<DailyExpenseSummary> = emptyList(),
    val dailyCoachingHeadline: String = "",
    val dailyCoachingSuggestions: List<String> = emptyList(),
    val budgetUsedPercent: Double = 0.0,
    val tobaccoAlcohol7d: Double = 0.0,
    val tobaccoAlcohol30d: Double = 0.0,
    val uncategorizedRecentCount: Int = 0,
    val uncategorizedRecentAmount: Double = 0.0,
    val investableSurplus: Double = 0.0,
    val topCategories30d: List<CategorySpend> = emptyList(),
    val allTimeCategories: List<CategorySpend> = emptyList(),
    val monthlyCashFlows: List<MonthlyCashFlow> = emptyList(),
    val hygieneReport: FinancialHygieneReport = FinancialHygieneReport(),
    val insights: List<ExecutiveInsight> = emptyList(),
    val forecast: CashFlowForecast? = null,
    val otherBanksBalance: Double = 0.0,
    val otherBanksMonthSpend: Double = 0.0,
    val wifeCashMonthSpend: Double = 0.0,
    val wifeCash30dSpend: Double = 0.0,
    val selfTransfer30d: Double = 0.0,
    val cashWalletBalance: Double = 0.0,
    val cashWalletMonthSpend: Double = 0.0,
    val unpaidShopCreditTotal: Double = 0.0,
    val unpaidShopCreditByShop: Map<String, Double> = emptyMap(),
    val shopCreditMonthSpend: Double = 0.0,
    val siddharthaBalance: Double = 0.0,
    val myraNabilBalance: Double = 0.0,
    val cumulativeLiquidBalance: Double = 0.0,
    val trueSpendableCash: Double = 0.0,
    val ipoActiveHoldTotal: Double = 0.0,
    val ipoAllottedPortfolioTotal: Double = 0.0,
    val activeIpoHolds: List<IpoHoldRecord> = emptyList(),
    val allIpoHolds: List<IpoHoldRecord> = emptyList(),
    val clientDeals: List<ClientDealRecord> = emptyList(),
    val clientPayableEscrowTotal: Double = 0.0,
    val clientNetMarginTotal: Double = 0.0,
    val clientNetMarginMonth: Double = 0.0
)
