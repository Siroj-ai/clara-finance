package com.personalsecretary.app

import com.personalsecretary.app.ai.AdvisorToolBox
import com.personalsecretary.app.ai.GeminiCloudAdvisorClient
import com.personalsecretary.app.ai.GeminiHttpResult
import com.personalsecretary.app.data.AccountType
import com.personalsecretary.app.data.CashFlowForecastEngine
import com.personalsecretary.app.data.ClientDealRecord
import com.personalsecretary.app.data.DayBookParserAndHygiene
import com.personalsecretary.app.data.EarningEntry
import com.personalsecretary.app.data.ExecutiveAnalyticsEngine
import com.personalsecretary.app.data.FinancialHygieneReport
import com.personalsecretary.app.data.IpoHoldRecord
import com.personalsecretary.app.data.SecretaryProfile
import com.personalsecretary.app.data.SsfSummary
import com.personalsecretary.app.data.TransactionRecord
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CashFlowForecastAndGeminiTest {

    private val json = Json { ignoreUnknownKeys = true }
    private val today = LocalDate.of(2026, 12, 15)

    private fun multiMonthDebitLedger(): List<TransactionRecord> {
        val list = mutableListOf<TransactionRecord>()
        var bal = 80_000.0
        var idCounter = 1
        fun addTx(date: String, desc: String, debit: Double, credit: Double, cat: String) {
            bal += credit - debit
            list += TransactionRecord(
                id = "tx_${idCounter++}",
                accountType = AccountType.DEBIT,
                dateIso = date,
                rawDate = date,
                description = desc,
                normalizedDescription = desc,
                debit = debit,
                credit = credit,
                balance = bal,
                category = cat
            )
        }

        // 4 completed months (Aug, Sep, Oct, Nov) + partial current month (Dec 1..15)
        val completedMonths = listOf("2026-08", "2026-09", "2026-10", "2026-11")
        completedMonths.forEachIndexed { idx, ym ->
            addTx("$ym-02", "Monthly Salary Credit", 0.0, 90_000.0, "Salary & Income")
            addTx("$ym-10", "Freelance Design Project", 0.0, 15_000.0 + (idx * 2_000.0), "Salary & Income")
            addTx("$ym-05", "House Rent Transfer", 18_000.0, 0.0, "Housing")
            addTx("$ym-22", "WorldLink Fiber Internet", 2_000.0, 0.0, "Utilities & Subscriptions")
            addTx("$ym-12", "Bhatbhateni Groceries", 8_000.0, 0.0, "Groceries")
            addTx("$ym-18", "Dinner & Cafe", 4_000.0, 0.0, "Food & Dining")
        }
        // Non-earned SSF loan credit in Oct must NOT inflate earned salary/side income
        addTx("2026-10-25", "SSF:Gap Loan Payment", 0.0, 100_000.0, "Financial & Investments")

        // Current month (Dec 1..15): Salary + Rent already cleared; WorldLink (day 22) still expected!
        // Food & Dining spiked high to trigger category velocity drift.
        addTx("2026-12-02", "Monthly Salary Credit", 0.0, 90_000.0, "Salary & Income")
        addTx("2026-12-05", "House Rent Transfer", 18_000.0, 0.0, "Housing")
        addTx("2026-12-08", "Bhatbhateni Groceries", 4_200.0, 0.0, "Groceries")
        addTx("2026-12-12", "Fine Dining & Friends", 6_500.0, 0.0, "Food & Dining")
        return list
    }

    @Test
    fun infersDebitCardEarningsRecurringBillsMonthEndAndSixMonthForecast() {
        val txns = multiMonthDebitLedger()
        val profile = SecretaryProfile(
            userName = "Siroj",
            currencySymbol = "Rs.",
            monthlySpendBudget = 40_000.0
        )
        val ssf = SsfSummary(refundableAmount = 500_000.0, totalDueAmount = 200_000.0, netEquity = 300_000.0)

        val forecast = CashFlowForecastEngine.computeForecast(
            transactions = txns,
            ssf = ssf,
            profile = profile,
            today = today
        )
        assertNotNull(forecast)
        forecast!!

        // Confidence & history
        assertEquals("High", forecast.confidenceLevel)
        assertEquals(4, forecast.historicalMonthsAnalyzed)

        // Debit Card Earnings inference: Salary = 90k avg, Side avg = (15+17+19+21)/4 = 18k; SSF 100k excluded!
        assertEquals(90_000.0, forecast.earnings.avgMonthlySalary, 1.0)
        assertEquals(18_000.0, forecast.earnings.avgMonthlySideIncome, 1.0)
        assertEquals(108_000.0, forecast.earnings.avgMonthlyEarnedIncome, 1.0)
        assertTrue(forecast.earnings.salaryReceivedThisMonth)
        assertEquals(2, forecast.earnings.expectedSalaryDayOfMonth)
        assertTrue("Expected positive income stability score", forecast.earnings.incomeStabilityScore >= 70)
        assertTrue("Expected rising side income trend > 0", forecast.earnings.incomeTrendPercent > 0.0)

        // Recurring bill radar: WorldLink (day 22, Rs. 2,000) is still expected this month; House Rent (day 5) cleared
        val worldLink = forecast.recurringItems.firstOrNull { it.label.contains("WorldLink", ignoreCase = true) }
        assertNotNull("Expected WorldLink recurring bill to be detected", worldLink)
        assertFalse("WorldLink (day 22) should be upcoming on Dec 15", worldLink!!.alreadyOccurredThisMonth)
        assertEquals(2_000.0, worldLink.typicalAmount, 1.0)

        val rent = forecast.recurringItems.firstOrNull { it.label.contains("Rent", ignoreCase = true) }
        assertNotNull("Expected House Rent recurring bill to be detected", rent)
        assertTrue("House Rent (day 5) should be marked already occurred", rent!!.alreadyOccurredThisMonth)

        // Month-end forecast sanity
        assertEquals(28_700.0, forecast.monthEnd.spentToDate, 1.0)
        assertTrue(forecast.monthEnd.expectedUpcomingBills >= 2_000.0)
        assertTrue(forecast.monthEnd.projectedTotalSpend >= forecast.monthEnd.spentToDate)
        assertTrue(forecast.monthEnd.projectedSpendLow <= forecast.monthEnd.projectedTotalSpend)
        assertTrue(forecast.monthEnd.projectedSpendHigh >= forecast.monthEnd.projectedTotalSpend)

        // 6-month forward projection sanity
        assertEquals(6, forecast.horizon6Months.size)
        assertTrue("Positive net savings expected over 3 months", forecast.projectedSavings3m > 0.0)
        assertTrue("6m savings should exceed 3m savings", forecast.projectedSavings6m > forecast.projectedSavings3m)
        assertTrue("Cash runway should be > 1 month", forecast.runwayMonthsAtCurrentBurn > 1.0)

        // Category drift: Food & Dining spiked in Dec (6,500 in 15d -> ~13.4k proj vs 4k 3m avg -> > +200%)
        val diningDrift = forecast.categoryDrifts.firstOrNull { it.category == "Food & Dining" }
        assertNotNull("Expected Food & Dining drift alert", diningDrift)
        assertTrue(diningDrift!!.isRising)
        assertTrue(diningDrift.driftPercent > 100.0)

        // Affordability what-if
        val affordableVerdict = CashFlowForecastEngine.evaluateAffordability(forecast, 10_000.0, profile)
        assertTrue(affordableVerdict.contains("affordable", ignoreCase = true))
        val unaffordableVerdict = CashFlowForecastEngine.evaluateAffordability(forecast, 900_000.0, profile)
        assertTrue(unaffordableVerdict.contains("Not safe", ignoreCase = true))
    }

    @Test
    fun geminiStructuredForecastSendsJsonSchemaParsesReportAndRedactsKeyOnFailure() = runTest {
        val txns = multiMonthDebitLedger()
        val profile = SecretaryProfile(
            userName = "Siroj",
            currencySymbol = "Rs.",
            monthlySpendBudget = 40_000.0,
            geminiApiKey = "AIzaTestSecretKey987654",
            geminiModelName = "gemini-2.5-flash"
        )
        val snapshot = ExecutiveAnalyticsEngine.computeSnapshot(
            transactions = txns,
            ssf = SsfSummary(),
            earnings = emptyList(),
            hygiene = FinancialHygieneReport(),
            profile = profile,
            today = today
        )
        val forecast = snapshot.forecast!!

        var capturedPayload = ""
        val client = GeminiCloudAdvisorClient(
            httpExecutor = { _, _, bodyJson ->
                capturedPayload = bodyJson
                val fakeResponseJson = """
                    {
                      "candidates": [{
                        "content": {
                          "parts": [{
                            "text": "{\"headline\":\"Projected to close near budget with strong surplus.\",\"spending_diagnosis\":\"Food & Dining is accelerating above your 3-month norm.\",\"earnings_diagnosis\":\"Salary Rs. 90,000 plus rising freelance income keep savings healthy.\",\"outlook_3_to_6_months\":\"Liquid balance grows steadily across the next 6 months.\",\"risk_flag\":\"Reserve Rs. 2,000 for WorldLink Fiber around day 22.\",\"recommendations\":[{\"title\":\"Trim dining pace\",\"detail\":\"Hold dining under Rs. 2,000 for the rest of December.\",\"impact_label\":\"Saves Rs. 4,500\",\"priority\":\"HIGH\",\"category\":\"Food & Dining\"}]}"
                          }]
                        }
                      }]
                    }
                """.trimIndent()
                GeminiHttpResult(200, fakeResponseJson)
            }
        )

        val result = client.generateFinancialForecast(
            profile = profile,
            snapshot = snapshot,
            forecast = forecast,
            today = today
        )
        assertTrue("Expected success: ${result.exceptionOrNull()}", result.isSuccess)
        val report = result.getOrThrow()
        assertTrue(report.isAiGenerated)
        assertEquals("Gemini 2.5 Flash", report.modelDisplayName)
        assertEquals(forecast.dataSignature, report.dataSignature)
        assertTrue(report.headline.contains("strong surplus"))
        assertEquals(1, report.recommendations.size)
        assertEquals("HIGH", report.recommendations.first().priority)
        assertTrue("Request must enable structured JSON output", capturedPayload.contains("\"responseMimeType\":\"application/json\""))
        assertTrue("Request must include responseSchema", capturedPayload.contains("\"responseSchema\""))

        // Verify error path redacts API key
        val failingClient = GeminiCloudAdvisorClient(
            httpExecutor = { _, _, _ ->
                GeminiHttpResult(400, """{"error":{"message":"Bad key AIzaTestSecretKey987654"}}""")
            }
        )
        val failed = failingClient.generateFinancialForecast(profile, snapshot, forecast, today)
        assertTrue(failed.isFailure)
        assertFalse(failed.exceptionOrNull()!!.message!!.contains("AIzaTestSecretKey987654"))
    }

    @Test
    fun advisorToolBoxExposesForecastAndEarningsToolsWithAffordabilityCheck() {
        val txns = multiMonthDebitLedger()
        val profile = SecretaryProfile(userName = "Siroj", currencySymbol = "Rs.", monthlySpendBudget = 40_000.0)
        val snapshot = ExecutiveAnalyticsEngine.computeSnapshot(
            transactions = txns,
            ssf = SsfSummary(),
            earnings = emptyList(),
            hygiene = FinancialHygieneReport(),
            profile = profile,
            today = today
        )
        val toolBox = AdvisorToolBox(
            snapshot = snapshot,
            profile = profile,
            transactions = txns,
            today = today
        )

        val forecastRaw = toolBox.executeTool(
            AdvisorToolBox.TOOL_GET_CASHFLOW_FORECAST,
            """{"hypothetical_expense":20000}"""
        )
        val fcObj = json.parseToJsonElement(forecastRaw).jsonObject
        assertTrue(fcObj["available"]!!.jsonPrimitive.boolean)
        assertEquals(6, fcObj["horizon_6_months"]!!.jsonArray.size)
        assertNotNull(fcObj["affordability_verdict"]?.jsonPrimitive?.content)

        val earningsRaw = toolBox.executeTool(AdvisorToolBox.TOOL_GET_EARNINGS_ANALYSIS, "{}")
        val earnObj = json.parseToJsonElement(earningsRaw).jsonObject
        assertTrue(earnObj["available"]!!.jsonPrimitive.boolean)
        assertEquals(90_000.0, earnObj["avg_monthly_salary"]!!.jsonPrimitive.double, 1.0)
        assertEquals(18_000.0, earnObj["avg_monthly_side_income"]!!.jsonPrimitive.double, 1.0)
        assertTrue(earnObj["income_stability_score"]!!.jsonPrimitive.int >= 70)
    }

    @Test
    fun wifeCashOtherBanksAndSelfTransfersTrackCleanlyWithoutDistortingBankBalance() {
        val baseTxns = multiMonthDebitLedger()
        val baseProfile = SecretaryProfile(userName = "Siroj", currencySymbol = "Rs.", monthlySpendBudget = 40_000.0)
        val baseSnap = ExecutiveAnalyticsEngine.computeSnapshot(
            transactions = baseTxns,
            ssf = SsfSummary(),
            earnings = emptyList(),
            hygiene = FinancialHygieneReport(),
            profile = baseProfile,
            today = today
        )

        val extendedTxns = baseTxns + listOf(
            // Non-repayable cash from wife for commute + cigarette today
            TransactionRecord(
                id = "wife_1",
                accountType = AccountType.WIFE_CASH,
                dateIso = "2026-12-15",
                rawDate = "12/15/2026",
                description = "Bus / Commute",
                normalizedDescription = "Bus / Commute",
                debit = 120.0,
                credit = 0.0,
                balance = 0.0,
                category = "Transportation",
                fundingSource = "Cash (Wife)"
            ),
            TransactionRecord(
                id = "wife_2",
                accountType = AccountType.WIFE_CASH,
                dateIso = "2026-12-15",
                rawDate = "12/15/2026",
                description = "Cigarette",
                normalizedDescription = "Cigarette",
                debit = 80.0,
                credit = 0.0,
                balance = 0.0,
                category = "Cigarette",
                fundingSource = "Cash (Wife)"
            ),
            // Self transfer from primary Debit Card to eSewa must NOT double-count as spending
            TransactionRecord(
                id = "self_xfer_1",
                accountType = AccountType.DEBIT,
                dateIso = "2026-12-14",
                rawDate = "12/14/2026",
                description = "eSewa load self transfer",
                normalizedDescription = "eSewa load self transfer",
                debit = 5_000.0,
                credit = 0.0,
                balance = baseSnap.debitBalance - 5_000.0,
                category = "Self Transfer"
            ),
            // Load into eSewa + actual QR spend from eSewa
            TransactionRecord(
                id = "other_1",
                accountType = AccountType.OTHER_BANK,
                dateIso = "2026-12-14",
                rawDate = "12/14/2026",
                description = "Load from Debit Card",
                normalizedDescription = "Load from Debit Card",
                debit = 0.0,
                credit = 5_000.0,
                balance = 5_000.0,
                category = "Self Transfer",
                fundingSource = "eSewa"
            ),
            TransactionRecord(
                id = "other_2",
                accountType = AccountType.OTHER_BANK,
                dateIso = "2026-12-15",
                rawDate = "12/15/2026",
                description = "eSewa QR Lunch",
                normalizedDescription = "eSewa QR Lunch",
                debit = 600.0,
                credit = 0.0,
                balance = 4_400.0,
                category = "Food & Dining",
                fundingSource = "eSewa"
            )
        )

        val snap = ExecutiveAnalyticsEngine.computeSnapshot(
            transactions = extendedTxns,
            ssf = SsfSummary(),
            earnings = emptyList(),
            hygiene = FinancialHygieneReport(),
            profile = baseProfile,
            today = today
        )

        // Wife cash counted in habits, todaySpend, and categories, NOT in own-bank budget spend
        assertEquals(200.0, snap.wifeCashMonthSpend, 0.01)
        assertEquals(200.0, snap.wifeCash30dSpend, 0.01)
        assertEquals(80.0, snap.tobaccoAlcohol7d, 0.01)
        assertEquals(80.0, snap.tobaccoAlcohol30d, 0.01)
        assertEquals(800.0, snap.todaySpend, 0.01) // 120 + 80 wife cash + 600 eSewa lunch
        assertTrue(snap.topCategories30d.any { it.category == "Cigarette" && it.amount == 80.0 })
        assertTrue(snap.topCategories30d.any { it.category == "Transportation" && it.amount == 120.0 })

        // Self transfer excluded from currentMonthExpense & forecast spentToDate; eSewa spend (600) included!
        assertEquals(5_000.0, snap.selfTransfer30d, 0.01)
        assertEquals(baseSnap.currentMonthExpense + 600.0, snap.currentMonthExpense, 0.01)
        assertEquals(4_400.0, snap.otherBanksBalance, 0.01)
        assertEquals(600.0, snap.otherBanksMonthSpend, 0.01)
        assertEquals(baseSnap.forecast!!.monthEnd.spentToDate + 600.0, snap.forecast!!.monthEnd.spentToDate, 0.01)

        // Gemini dossier & AdvisorToolBox expose Cash (Wife) & Other Banks accurately
        val fc = requireNotNull(snap.forecast)
        val geminiCtx = CashFlowForecastEngine.buildGeminiForecastContext(snap, fc, baseProfile)
        assertTrue(geminiCtx.contains("Cash (Wife"))
        assertTrue(geminiCtx.contains("Other Banks"))
        assertTrue(geminiCtx.contains("Self Transfers Excluded"))

        val toolBox = AdvisorToolBox(snap, baseProfile, extendedTxns, today)
        val wifeTotals = json.parseToJsonElement(
            toolBox.executeTool(AdvisorToolBox.TOOL_QUERY_LEDGER_TOTALS, """{"account":"wife_cash","direction":"debit"}""")
        ).jsonObject
        assertEquals(200.0, wifeTotals["total_debit"]!!.jsonPrimitive.double, 0.01)

        val otherTotals = json.parseToJsonElement(
            toolBox.executeTool(AdvisorToolBox.TOOL_QUERY_LEDGER_TOTALS, """{"account":"other_bank","direction":"debit"}""")
        ).jsonObject
        assertEquals(600.0, otherTotals["total_debit"]!!.jsonPrimitive.double, 0.01)
    }

    @Test
    fun cashWalletAtmConversionAndShopCreditKhataSettlementPreventDoubleCounting() {
        val baseTxns = multiMonthDebitLedger()
        val profile = SecretaryProfile(userName = "Siroj", currencySymbol = "Rs.", monthlySpendBudget = 40_000.0)
        val earningsSheet = listOf(
            EarningEntry("Manghsir", "Bonus", 25_000.0),
            EarningEntry("Poush", "Consulting", 12_000.0)
        )
        val baseSnap = ExecutiveAnalyticsEngine.computeSnapshot(
            transactions = baseTxns,
            ssf = SsfSummary(),
            earnings = earningsSheet,
            hygiene = FinancialHygieneReport(),
            profile = profile,
            today = today
        )

        // 1. ATM withdrawal (Rs. 10,000) moved to Cash Wallet + Rs. 1,500 spent from Cash Wallet
        val atmBankTx = TransactionRecord(
            id = "atm_bank_1",
            accountType = AccountType.DEBIT,
            dateIso = "2026-12-13",
            rawDate = "12/13/2026",
            description = "ATM WDL -00423302-NABIL-NABIL",
            normalizedDescription = "ATM WDL -00423302-NABIL-NABIL",
            debit = 10_000.0,
            credit = 0.0,
            balance = baseSnap.debitBalance - 10_000.0,
            category = "Self Transfer",
            settledByTxId = DayBookParserAndHygiene.FLAG_MOVED_TO_CASH_WALLET
        )
        assertTrue(DayBookParserAndHygiene.isAtmWithdrawal(atmBankTx))
        assertTrue(DayBookParserAndHygiene.isSelfTransfer(atmBankTx))

        val cashLoadTx = TransactionRecord(
            id = "cash_load_1",
            accountType = AccountType.CASH_WALLET,
            dateIso = "2026-12-13",
            rawDate = "12/13/2026",
            description = "ATM Cash Load: ATM WDL -00423302-NABIL-NABIL",
            normalizedDescription = "ATM Cash Load: ATM WDL -00423302-NABIL-NABIL",
            debit = 0.0,
            credit = 10_000.0,
            balance = 10_000.0,
            category = "Self Transfer",
            fundingSource = "Cash Wallet",
            settledByTxId = atmBankTx.id
        )
        val cashSpendTx = TransactionRecord(
            id = "cash_spend_1",
            accountType = AccountType.CASH_WALLET,
            dateIso = "2026-12-14",
            rawDate = "12/14/2026",
            description = "Fresh Vegetables Cash",
            normalizedDescription = "Fresh Vegetables Cash",
            debit = 1_500.0,
            credit = 0.0,
            balance = 8_500.0,
            category = "Groceries",
            fundingSource = "Cash Wallet"
        )

        val afterCashTxns = baseTxns + listOf(atmBankTx, cashLoadTx, cashSpendTx)
        val cashSnap = ExecutiveAnalyticsEngine.computeSnapshot(
            transactions = afterCashTxns,
            ssf = SsfSummary(),
            earnings = earningsSheet,
            hygiene = FinancialHygieneReport(),
            profile = profile,
            today = today
        )
        // Net worth drops ONLY by Rs. 1,500 spent (bank -10k + cashWallet +8.5k = -1.5k), NOT Rs. 11,500!
        assertEquals(8_500.0, cashSnap.cashWalletBalance, 0.01)
        assertEquals(1_500.0, cashSnap.cashWalletMonthSpend, 0.01)
        assertEquals(baseSnap.currentMonthExpense + 1_500.0, cashSnap.currentMonthExpense, 0.01)
        assertEquals(baseSnap.netWorthEstimate - 1_500.0, cashSnap.netWorthEstimate, 0.01)
        assertEquals(baseSnap.forecast!!.monthEnd.spentToDate + 1_500.0, cashSnap.forecast!!.monthEnd.spentToDate, 0.01)

        // 2. Two unpaid Shop Credit (Khata) purchases at Kirana: Rs. 1,200 Groceries + Rs. 300 Cigarette
        val khataGrocery = TransactionRecord(
            id = "khata_1",
            accountType = AccountType.SHOP_CREDIT,
            dateIso = "2026-12-14",
            rawDate = "12/14/2026",
            description = "Rice & Oil",
            normalizedDescription = "Rice & Oil",
            debit = 1_200.0,
            credit = 0.0,
            balance = 0.0,
            category = "Groceries",
            fundingSource = "Kirana"
        )
        val khataCig = TransactionRecord(
            id = "khata_2",
            accountType = AccountType.SHOP_CREDIT,
            dateIso = "2026-12-15",
            rawDate = "12/15/2026",
            description = "Cigarette pack",
            normalizedDescription = "Cigarette pack",
            debit = 300.0,
            credit = 0.0,
            balance = 0.0,
            category = "Cigarette",
            fundingSource = "Kirana"
        )
        val unpaidKhataTxns = afterCashTxns + listOf(khataGrocery, khataCig)
        val unpaidSnap = ExecutiveAnalyticsEngine.computeSnapshot(
            transactions = unpaidKhataTxns,
            ssf = SsfSummary(),
            earnings = earningsSheet,
            hygiene = FinancialHygieneReport(),
            profile = profile,
            today = today
        )
        assertEquals(1_500.0, unpaidSnap.unpaidShopCreditTotal, 0.01)
        assertEquals(1_500.0, unpaidSnap.unpaidShopCreditByShop["Kirana"] ?: 0.0, 0.01)
        assertEquals(300.0, unpaidSnap.tobaccoAlcohol30d, 0.01)
        assertEquals(cashSnap.currentMonthExpense + 1_500.0, unpaidSnap.currentMonthExpense, 0.01)
        assertEquals(cashSnap.netWorthEstimate - 1_500.0, unpaidSnap.netWorthEstimate, 0.01)
        assertTrue(
            "Unpaid Khata should reduce projected month-end closing balance",
            unpaidSnap.forecast!!.monthEnd.projectedClosingDebitBalance <
                cashSnap.forecast.monthEnd.projectedClosingDebitBalance - 1_000.0
        )

        // Verify AdvisorToolBox exposes Cash Wallet, Shop Credit, and Earnings vs Salary rows
        val toolBox = AdvisorToolBox(
            snapshot = unpaidSnap,
            profile = profile,
            transactions = unpaidKhataTxns,
            today = today,
            earnings = earningsSheet
        )
        val bsObj = json.parseToJsonElement(
            toolBox.executeTool(AdvisorToolBox.TOOL_GET_BALANCE_SHEET, "{}")
        ).jsonObject
        assertEquals(8_500.0, bsObj["cash_wallet_balance"]!!.jsonPrimitive.double, 0.01)
        assertEquals(1_500.0, bsObj["unpaid_shop_credit_total"]!!.jsonPrimitive.double, 0.01)
        assertEquals(1, bsObj["unpaid_shop_credit_by_shop"]!!.jsonArray.size)

        val earnObj = json.parseToJsonElement(
            toolBox.executeTool(AdvisorToolBox.TOOL_GET_EARNINGS_ANALYSIS, "{}")
        ).jsonObject
        val sheetEntries = earnObj["earnings_vs_salary_sheet_entries"]!!.jsonArray
        assertEquals(2, sheetEntries.size)
        assertEquals("Bonus", sheetEntries[0].jsonObject["source"]!!.jsonPrimitive.content)

        // 3. Settle Kirana khata with a bank "cleared" Debit row (Rs. 1,500) -> zero double-counting!
        val clearedBankTx = TransactionRecord(
            id = "bank_clear_1",
            accountType = AccountType.DEBIT,
            dateIso = "2026-12-15",
            rawDate = "12/15/2026",
            description = "cleared",
            normalizedDescription = "cleared",
            debit = 1_500.0,
            credit = 0.0,
            balance = atmBankTx.balance - 1_500.0,
            category = "Self Transfer",
            settledByTxId = DayBookParserAndHygiene.FLAG_SETTLED_SHOP_CREDIT
        )
        val settledTxns = afterCashTxns + listOf(
            khataGrocery.copy(settledByTxId = clearedBankTx.id),
            khataCig.copy(settledByTxId = clearedBankTx.id),
            clearedBankTx
        )
        val settledSnap = ExecutiveAnalyticsEngine.computeSnapshot(
            transactions = settledTxns,
            ssf = SsfSummary(),
            earnings = earningsSheet,
            hygiene = FinancialHygieneReport(),
            profile = profile,
            today = today
        )
        assertEquals(0.0, settledSnap.unpaidShopCreditTotal, 0.01)
        assertTrue(settledSnap.unpaidShopCreditByShop.isEmpty())
        // Expense and Net Worth remain IDENTICAL after settlement (bank -1.5k cancels unpaid khata -1.5k -> 0 net change)!
        assertEquals(unpaidSnap.currentMonthExpense, settledSnap.currentMonthExpense, 0.01)
        assertEquals(unpaidSnap.netWorthEstimate, settledSnap.netWorthEstimate, 0.01)
    }

    @Test
    fun multiBankCumulativeBalanceCrossBankFeePairingIpoHoldAndClientDealMargin() {
        val rawDebit = listOf(
            listOf("Date", "Description", "Debit", "Credit", "Balance", "Category"),
            listOf("11/29/2026", "Opening", "", "150000", "150000.00", "Salary & Income"),
            // Real Nabil -> Siddhartha transfer with Rs. 8 ConnectIPS fee
            listOf("11/30/2026", "ACCOUNTFT:Siroj Gurung-Transfer", "147158", "", "2842.00", "Transfers"),
            // Overlapping Myra IPO row inside Debit Card that must be deduplicated cleanly
            listOf("12/6/2026", "C-ASBA FEE - IPO - HIM PARBAT HYDROPOWER LIMITED", "5", "", "95.22", "Financial & Investments"),
            listOf("12/21/2026", "khaja", "130", "", "999.24", "Food & Dining")
        )
        val rawSiddhartha = listOf(
            listOf("Date", "Description", "Debit", "Credit", "Balance", "Category"),
            listOf("11/30/2026", "cIPS Fund Trf frm IPS E-PAYMENT I-", "", "147150", "", "Transfers"),
            listOf("12/21/2026", "Balance Anchor (BankSmart Verified)", "", "", "7661.71", "Self Transfer")
        )
        val rawMyra = listOf(
            listOf("Date", "Description", "Debit", "Credit", "Balance", "Category"),
            listOf("12/4/2026", "SIROJ GURUNG", "", "100", "1100.22", "Self Transfer"),
            listOf("12/6/2026", "C-ASBA FEE - IPO - HIM PARBAT HYDROPOWER LIMITED", "5", "", "95.22", "Financial & Investments"),
            listOf("12/20/2026", "cig", "10", "", "236.22", "Cigarette")
        )

        val bundle = DayBookParserAndHygiene.buildBundle(
            rawDebitRows = rawDebit,
            rawCreditRows = emptyList(),
            rawSsfRows = emptyList(),
            rawEarningsRows = emptyList(),
            abbreviations = DayBookParserAndHygiene.defaultAbbreviations(),
            syncedLabel = "Test",
            rawSiddharthaRows = rawSiddhartha,
            rawMyraRows = rawMyra
        )

        // 1. Myra overlap removed from DEBIT; cross-bank ConnectIPS transfer (147,158 vs 147,150) auto-paired as Self Transfer!
        val nabilXfer = bundle.transactions.first { it.accountType == AccountType.DEBIT && it.debit == 147_158.0 }
        val sblXfer = bundle.transactions.first { it.accountType == AccountType.SIDDHARTHA && it.credit == 147_150.0 }
        assertTrue(DayBookParserAndHygiene.isSelfTransfer(nabilXfer))
        assertTrue(DayBookParserAndHygiene.isSelfTransfer(sblXfer))
        assertEquals(0, bundle.transactions.count { it.accountType == AccountType.DEBIT && it.description.contains("HIM PARBAT") })

        // 2. IPO C-ASBA Rs. 1,000 hold auto-detected on Myra's account without flagging a balance gap!
        assertEquals(1, bundle.detectedIpoHolds.size)
        val ipoHold = bundle.detectedIpoHolds.first()
        assertEquals(1_000.0, ipoHold.holdAmount, 0.01)
        assertEquals(AccountType.MYRA_NABIL, ipoHold.accountType)
        assertTrue(ipoHold.companyName.contains("HIM PARBAT", ignoreCase = true))
        assertTrue(ipoHold.isActive)
        assertFalse(bundle.hygieneReport.balanceAnomalies.any { it.description.contains("HIM PARBAT", ignoreCase = true) })

        // 3. Client Deal Pass-Through (Namaste Travel Pvt Ltd): client pays 70,000 -> 62,000 party + 3,000 office -> 5,000 net margin
        val clientCreditTx = TransactionRecord(
            id = "client_in_1",
            accountType = AccountType.DEBIT,
            dateIso = "2026-12-15",
            rawDate = "12/15/2026",
            description = "Claudio Failoni 3 pax",
            normalizedDescription = "Claudio Failoni 3 pax",
            debit = 0.0,
            credit = 70_000.0,
            balance = 999.24,
            category = "Client Pass-Through",
            settledByTxId = DayBookParserAndHygiene.FLAG_CLIENT_PASS_THROUGH,
            dealId = "deal_1",
            dealRole = "CLIENT_RECEIPT"
        )
        val openDeal = ClientDealRecord(
            id = "deal_1",
            clientName = "Claudio Failoni 3 pax",
            partyName = "Namaste Travel Pvt Ltd",
            createdDateIso = "2026-12-15",
            clientReceived = 70_000.0,
            expectedPartyPayable = 62_000.0,
            expectedOfficeShare = 3_000.0,
            status = "OPEN"
        )

        val profile = SecretaryProfile(userName = "Siroj", currencySymbol = "Rs.", monthlySpendBudget = 60_000.0)
        val txnsWithDeal = bundle.transactions + clientCreditTx
        val snapOpen = ExecutiveAnalyticsEngine.computeSnapshot(
            transactions = txnsWithDeal,
            ssf = SsfSummary(),
            earnings = emptyList(),
            hygiene = bundle.hygieneReport,
            profile = profile,
            today = LocalDate.of(2026, 12, 21),
            ipoHolds = bundle.detectedIpoHolds,
            clientDeals = listOf(openDeal)
        )

        // Cumulative Liquid Cash = 999.24 (Nabil) + 7,661.71 (Siddhartha) + 236.22 (Myra) = 8,897.17
        assertEquals(999.24, snapOpen.debitBalance, 0.01)
        assertEquals(7_661.71, snapOpen.siddharthaBalance, 0.01)
        assertEquals(236.22, snapOpen.myraNabilBalance, 0.01)
        assertEquals(8_897.17, snapOpen.cumulativeLiquidBalance, 0.01)
        assertEquals(1_000.0, snapOpen.ipoActiveHoldTotal, 0.01)
        assertEquals(65_000.0, snapOpen.clientPayableEscrowTotal, 0.01)
        assertEquals(5_000.0, snapOpen.clientNetMarginTotal, 0.01)
        // True Spendable deducts escrow owed to Namaste Travel; Net Worth includes +1,000 IPO Hold - 65,000 Escrow
        assertEquals(8_897.17 - 65_000.0, snapOpen.trueSpendableCash, 0.01)
        assertEquals(8_897.17 + 1_000.0 - 65_000.0, snapOpen.netWorthEstimate, 0.01)
        // Only the 5,000 net margin counts as currentMonthIncome (NOT 70,000 gross pass-through!)
        assertEquals(5_000.0, snapOpen.currentMonthIncome, 0.01)

        // Link 62,000 Namaste Travel debit + 3,000 office debit -> ZERO personal expense inflation!
        val namasteDebit = TransactionRecord(
            id = "namaste_out_1",
            accountType = AccountType.DEBIT,
            dateIso = "2026-12-16",
            rawDate = "12/16/2026",
            description = "MPAY FPQR NAMASTE TRAVEL PVT. LTD.",
            normalizedDescription = "MPAY FPQR NAMASTE TRAVEL PVT. LTD.",
            debit = 62_000.0,
            credit = 0.0,
            balance = 999.24,
            category = "Client Pass-Through",
            settledByTxId = DayBookParserAndHygiene.FLAG_CLIENT_PASS_THROUGH,
            dealId = "deal_1",
            dealRole = "PARTY_PAYMENT"
        )
        val settledDeal = openDeal.copy(actualPartyPaid = 62_000.0, actualOfficePaid = 3_000.0, status = "SETTLED")
        val snapSettled = ExecutiveAnalyticsEngine.computeSnapshot(
            transactions = txnsWithDeal + namasteDebit,
            ssf = SsfSummary(),
            earnings = emptyList(),
            hygiene = bundle.hygieneReport,
            profile = profile,
            today = LocalDate.of(2026, 12, 21),
            ipoHolds = listOf(ipoHold.copy(status = "ALLOTTED")),
            clientDeals = listOf(settledDeal)
        )
        assertEquals(0.0, snapSettled.clientPayableEscrowTotal, 0.01)
        assertEquals(5_000.0, snapSettled.clientNetMarginTotal, 0.01)
        assertEquals(snapOpen.currentMonthExpense, snapSettled.currentMonthExpense, 0.01)
        assertEquals(0.0, snapSettled.ipoActiveHoldTotal, 0.01)
        assertEquals(1_000.0, snapSettled.ipoAllottedPortfolioTotal, 0.01)

        // AdvisorToolBox exposes all multi-bank, IPO hold, and Client Deal balances
        val toolBox = AdvisorToolBox(snapOpen, profile, txnsWithDeal, LocalDate.of(2026, 12, 21))
        val bs = json.parseToJsonElement(toolBox.executeTool(AdvisorToolBox.TOOL_GET_BALANCE_SHEET, "{}")).jsonObject
        assertEquals(7_661.71, bs["siddhartha_bank_balance"]!!.jsonPrimitive.double, 0.01)
        assertEquals(236.22, bs["myra_nabil_balance"]!!.jsonPrimitive.double, 0.01)
        assertEquals(8_897.17, bs["cumulative_liquid_balance"]!!.jsonPrimitive.double, 0.01)
        assertEquals(1_000.0, bs["ipo_active_hold_total"]!!.jsonPrimitive.double, 0.01)
        assertEquals(65_000.0, bs["client_payable_escrow_total"]!!.jsonPrimitive.double, 0.01)
        assertEquals(5_000.0, bs["client_net_margin_total"]!!.jsonPrimitive.double, 0.01)
    }

    @Test
    fun casbaAllotmentAutoAllotsIpoWithoutFalseCrossBankPairingAndPrunesStaleHistoricalHolds() {
        val rawDebit = listOf(
            listOf("Date", "Description", "Debit", "Credit", "Balance", "Category"),
            // 7-month-old May 2026 C-ASBA row whose Rs. 1,150 gap never matched a release
            listOf("5/7/2026", "Khaja", "110", "", "1644.66", "Food & Dining"),
            listOf("5/8/2026", "C-ASBA Fee - IPO-TAKSAR PIKHUWA KHOLA", "5", "", "489.66", "Financial & Investments"),
            // Dec 20 Nabil +1,000 credit (must NOT falsely pair with Dec 22 Myra CASBA ALLOT -1,000!)
            listOf("12/20/2026", "ACCOUNTFT:Siroj Gurung VCC", "", "1000", "1219.24", "Transfers"),
            listOf("12/21/2026", "khaja", "130", "", "999.24", "Food & Dining")
        )
        val rawMyra = listOf(
            listOf("Date", "Description", "Debit", "Credit", "Balance", "Category"),
            listOf("12/4/2026", "SIROJ GURUNG", "", "100", "1100.22", "Self Transfer"),
            listOf("12/6/2026", "C-ASBA FEE - IPO - HIM PARBAT HYDROPOWER LIMITED", "5", "", "95.22", "Financial & Investments"),
            listOf("12/20/2026", "cig", "10", "", "236.22", "Cigarette"),
            listOf("12/22/2026", "CASBA ALLOT OF IPO-HIM PARBAT  HYDROPOWER LIMITED", "1000", "", "236.22", "")
        )

        val bundle = DayBookParserAndHygiene.buildBundle(
            rawDebitRows = rawDebit,
            rawCreditRows = emptyList(),
            rawSsfRows = emptyList(),
            rawEarningsRows = emptyList(),
            abbreviations = DayBookParserAndHygiene.defaultAbbreviations(),
            syncedLabel = "Test",
            rawMyraRows = rawMyra
        )

        // 1. Stale May 2026 Taksar hold (>45d old) is pruned; Him Parbat auto-resolved to ALLOTTED (NOT RELEASED!)
        assertEquals(1, bundle.detectedIpoHolds.size)
        val himParbat = bundle.detectedIpoHolds.first()
        assertTrue(himParbat.companyName.contains("HIM PARBAT", ignoreCase = true))
        assertTrue("Expected CASBA ALLOT to resolve hold to ALLOTTED", himParbat.isAllotted)
        assertEquals(1_000.0, himParbat.holdAmount, 0.01)
        assertEquals("2026-12-22", himParbat.resolvedDateIso)

        // 2. CASBA ALLOT debit is NOT falsely paired as a cross-bank transfer with Dec 20 Nabil VCC credit!
        val allotTx = bundle.transactions.first { it.description.contains("CASBA ALLOT", ignoreCase = true) }
        val vccTx = bundle.transactions.first { it.description.contains("VCC", ignoreCase = true) }
        assertFalse("CASBA ALLOT must not be flagged as cross-bank transfer", allotTx.settledByTxId == DayBookParserAndHygiene.FLAG_CROSS_BANK_TRANSFER)
        assertFalse("Nabil VCC credit must not be paired with Myra CASBA ALLOT", vccTx.settledByTxId == DayBookParserAndHygiene.FLAG_CROSS_BANK_TRANSFER)
        assertTrue("CASBA ALLOT must be excluded from lifestyle consumption spend", DayBookParserAndHygiene.isNonConsumptionTransfer(allotTx))
        assertFalse("CASBA ALLOT must not trigger a running balance anomaly", allotTx.isBalanceAnomaly)

        // 3. Reconciling previously cached stale/active holds cleans up Taksar and upgrades Him Parbat to ALLOTTED
        val oldCachedHolds = listOf(
            IpoHoldRecord(
                id = "ipo_myra_old",
                companyName = "HIM PARBAT HYDROPOWER LIMITED",
                appliedDateIso = "2026-12-06",
                holdAmount = 1_000.0,
                accountType = AccountType.MYRA_NABIL,
                sourceTxFingerprint = "MYRA_NABIL|2026-12-06|500|0|9522",
                status = "ACTIVE"
            ),
            IpoHoldRecord(
                id = "ipo_taksar_old",
                companyName = "TAKSAR PIKHUWA KHOLA",
                appliedDateIso = "2026-05-08",
                holdAmount = 1_150.0,
                accountType = AccountType.DEBIT,
                sourceTxFingerprint = "DEBIT|2026-05-08|500|0|48966",
                status = "ACTIVE"
            )
        )
        val reconciled = DayBookParserAndHygiene.reconcileIpoHoldsWithTransactions(
            existingHolds = oldCachedHolds,
            transactions = bundle.transactions,
            referenceDate = LocalDate.of(2026, 12, 22)
        )
        assertEquals(1, reconciled.size)
        assertTrue(reconciled.first().isAllotted)
        assertEquals("2026-12-22", reconciled.first().resolvedDateIso)

        // 4. Winsorized daily mean dampens a single extreme Rs. 62,000 outlier day
        val rawDays = List(20) { 200.0 } + listOf(62_000.0)
        val rawMean = rawDays.average()
        val robustMean = CashFlowForecastEngine.winsorizedDailyMean(rawDays)
        assertTrue("Expected raw mean > 3000 ($rawMean) to be dampened below 1000 ($robustMean)", rawMean > 3_000.0 && robustMean < 1_000.0)
    }
}
