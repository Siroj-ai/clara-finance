package com.personalsecretary.app

import com.personalsecretary.app.ai.AdvisorToolBox
import com.personalsecretary.app.ai.GeminiCloudAdvisorClient
import com.personalsecretary.app.ai.GeminiHttpResult
import com.personalsecretary.app.data.AccountType
import com.personalsecretary.app.data.CashFlowForecastEngine
import com.personalsecretary.app.data.ExecutiveAnalyticsEngine
import com.personalsecretary.app.data.FinancialHygieneReport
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
}
