package com.personalsecretary.app

import com.personalsecretary.app.data.AccountType
import com.personalsecretary.app.data.DailySpendStatus
import com.personalsecretary.app.data.DayBookParserAndHygiene
import com.personalsecretary.app.data.ExecutiveAnalyticsEngine
import com.personalsecretary.app.data.FinancialHygieneReport
import com.personalsecretary.app.data.SecretaryProfile
import com.personalsecretary.app.data.SsfSummary
import com.personalsecretary.app.data.TransactionRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DailySpendAndHygieneTest {

    @Test
    fun dossierIncludesYesterdaySpendEvenWithOldCreditCardTailAndTriggersSmartInsights() {
        val today = LocalDate.of(2026, 11, 26)
        assertEquals("Tobacco & Alcohol", DayBookParserAndHygiene.inferCategory("cigare", 55.0, 0.0))
        assertEquals("Financial & Investments", DayBookParserAndHygiene.inferCategory("DP-NABIL STOCK DEALER", 200.0, 0.0))
        assertEquals("Groceries", DayBookParserAndHygiene.inferCategory("Milk and Curd", 140.0, 0.0))
        assertEquals("Home & Garden", DayBookParserAndHygiene.inferCategory("HOUSE EXPENSES", 10000.0, 0.0))
        assertEquals("Transportation", DayBookParserAndHygiene.inferCategory("Pathao ride", 180.0, 0.0))
        assertEquals("Healthcare", DayBookParserAndHygiene.inferCategory("Pharmacy medicine", 350.0, 0.0))
        assertEquals("Salary & Income", DayBookParserAndHygiene.inferCategory("Monthly Salary", 0.0, 45000.0))

        // Debit transactions followed by old Credit Card rows at the tail
        val txns = listOf(
            TransactionRecord("d1", AccountType.DEBIT, "2026-11-24", "11/24/2026", "cigare", "cigare", 250.0, 0.0, 96200.0, "Tobacco & Alcohol"),
            TransactionRecord("d2", AccountType.DEBIT, "2026-11-25", "11/25/2026", "DP-NABIL", "DP-NABIL STOCK DEALER", 200.0, 0.0, 96000.0, "Financial & Investments"),
            TransactionRecord("d3", AccountType.DEBIT, "2026-11-25", "11/25/2026", "REF-990123", "REF-990123", 150.0, 0.0, 95850.0, "Uncategorized"),
            TransactionRecord("d4", AccountType.DEBIT, "2026-11-25", "11/25/2026", "City Salon", "City Salon", 500.0, 0.0, 95350.0, "Household & Personal"),
            // Old Credit Card rows at the tail
            TransactionRecord("c1", AccountType.CREDIT, "2025-11-26", "11/26/2025", "Shoes", "Shoes", 900.0, 0.0, -4000.0, "Household & Personal"),
            TransactionRecord("c2", AccountType.CREDIT, "2025-12-10", "12/10/2025", "Gift", "Gift", 1500.0, 0.0, -5500.0, "Uncategorized"),
            TransactionRecord("c3", AccountType.CREDIT, "2026-05-31", "5/31/2026", "Card Fee", "Card Fee", 4500.0, 0.0, -10000.0, "Uncategorized")
        )

        val profile = SecretaryProfile(userName = "Client", monthlySpendBudget = 35000.0)
        val snap = ExecutiveAnalyticsEngine.computeSnapshot(
            transactions = txns,
            ssf = SsfSummary(),
            earnings = emptyList(),
            hygiene = FinancialHygieneReport(uniqueDebitRows = 4),
            profile = profile,
            today = today
        )

        assertEquals(0.0, snap.todaySpend, 0.01)
        assertEquals(850.0, snap.yesterdaySpend, 0.01)
        assertEquals(250.0, snap.tobaccoAlcohol7d, 0.01)
        assertEquals(1, snap.uncategorizedRecentCount)
        assertEquals(50350.0, snap.investableSurplus, 0.01)

        assertTrue(snap.insights.any { it.id == "habit_spend" })
        assertTrue(snap.insights.any { it.id == "uncategorized_clarify" })

        val dossier = ExecutiveAnalyticsEngine.buildGemmaDossier(
            snapshot = snap,
            profile = profile,
            recentTransactions = txns,
            userQuery = "What was my spending yesterday?",
            today = today
        )
        assertTrue(dossier.contains("Today: 2026-11-26"))
        assertTrue(dossier.contains("Yesterday: 2026-11-25"))
        assertTrue(dossier.contains("Yesterday (2026-11-25) Spending: Rs. 850.00 (3 txns)"))
        assertTrue(dossier.contains("DP-NABIL STOCK DEALER"))
        assertTrue(dossier.contains("REF-990123"))
        assertTrue(dossier.contains("City Salon"))

        val detReply = ExecutiveAnalyticsEngine.buildDeterministicReply(
            userQuery = "What was my spending yesterday?",
            snapshot = snap,
            profile = profile,
            transactions = txns,
            today = today
        )
        assertTrue(detReply.contains("850.00"))
        assertTrue(detReply.contains("City Salon"))
        assertTrue(detReply.contains("REF-990123"))
    }

    @Test
    fun computesDailyExpenses14dAndTailoredCoachingSuggestions() {
        val today = LocalDate.of(2026, 11, 26)
        val profile = SecretaryProfile(userName = "Client", monthlySpendBudget = 30000.0) // Rs. 1,000/day cap
        val txns = listOf(
            TransactionRecord("t1", AccountType.DEBIT, "2026-11-22", "11/22/2026", "Groceries", "Groceries", 2500.0, 0.0, 80000.0, "Food & Dining"),
            TransactionRecord("t2", AccountType.DEBIT, "2026-11-24", "11/24/2026", "cigare", "cigare", 180.0, 0.0, 79820.0, "Tobacco & Alcohol"),
            TransactionRecord("t3", AccountType.DEBIT, "2026-11-25", "11/25/2026", "Lunch", "Lunch", 450.0, 0.0, 79370.0, "Food & Dining"),
            TransactionRecord("t4", AccountType.DEBIT, "2026-11-25", "11/25/2026", "REF-555", "REF-555", 150.0, 0.0, 79220.0, "Uncategorized")
        )

        val snap = ExecutiveAnalyticsEngine.computeSnapshot(
            transactions = txns,
            ssf = SsfSummary(),
            earnings = emptyList(),
            hygiene = FinancialHygieneReport(uniqueDebitRows = 4),
            profile = profile,
            today = today
        )

        assertEquals(1000.0, snap.dailyBudgetAllowance, 0.01)
        assertEquals(14, snap.dailyExpenses14d.size)

        val day22 = snap.dailyExpenses14d.first { it.dateIso == "2026-11-22" }
        val day24 = snap.dailyExpenses14d.first { it.dateIso == "2026-11-24" }
        val day25 = snap.dailyExpenses14d.first { it.dateIso == "2026-11-25" }
        val day26 = snap.dailyExpenses14d.first { it.dateIso == "2026-11-26" }

        assertEquals(DailySpendStatus.OVER_BUDGET, day22.status)
        assertTrue(day22.advice.contains("Exceeded daily cap"))
        assertEquals(180.0, day24.tobaccoAlcoholSpend, 0.01)
        assertTrue(day24.advice.contains("Tobacco & Alcohol"))
        assertEquals(DailySpendStatus.UNDER_BUDGET, day25.status)
        assertEquals(2, day25.txCount)
        assertEquals(1, day25.uncategorizedCount)
        assertEquals(DailySpendStatus.NO_SPEND, day26.status)
        assertEquals("Today", day26.dayShortLabel)

        assertTrue(snap.dailyCoachingHeadline.isNotBlank())
        assertTrue(snap.dailyCoachingSuggestions.size >= 2)
        assertTrue(snap.dailyCoachingSuggestions.any { it.contains("Tobacco & Alcohol") })
        assertTrue(snap.dailyCoachingSuggestions.any { it.contains("2026-11-22") })

        val dailyReply = ExecutiveAnalyticsEngine.buildDeterministicReply(
            userQuery = "Analyze my daily expenses",
            snapshot = snap,
            profile = profile,
            transactions = txns,
            today = today
        )
        assertTrue(dailyReply.contains("Daily Expense Coach"))
        assertTrue(dailyReply.contains("2026-11-25"))
        assertTrue(dailyReply.contains("Suggestions:"))

        val verified = ExecutiveAnalyticsEngine.buildVerifiedFactsBlock(
            userQuery = "What was my spending yesterday?",
            snapshot = snap,
            profile = profile,
            transactions = txns,
            today = today
        )
        assertTrue(verified.contains("2026-11-25"))
        assertTrue(verified.contains("600.00"))
        assertTrue(verified.contains("Lunch"))

        val generalVerified = ExecutiveAnalyticsEngine.buildVerifiedFactsBlock(
            userQuery = "Give me a quick executive overview",
            snapshot = snap,
            profile = profile,
            transactions = txns,
            today = today
        )
        assertTrue(generalVerified.contains("79,220.00"))
        assertTrue(generalVerified.contains("1,000.00/d"))

        assertEquals(
            "Yesterday 2026-11-25: Rs. 850.00, today Rs. 0.00, min Rs. 1,000.00, budget 445.2%",
            ExecutiveAnalyticsEngine.sanitizeGemmaNumericGlitches(
                "Yesterday 2026-1111-25: Rs. 850.0.000, today Rs. 0.000.00, min Rs. 1,0000.00, budget 44445.2%"
            )
        )

        val refCorpus = "Yesterday: Rs. 1,730.00 | Daily Cap: Rs. 1,166.67 | Investable Surplus: Rs. 100,183.98"
        assertEquals(
            "Yesterday's Rs. 1,730.00 exceeded the Rs. 1,166.67 daily target with Rs. 100,183.98 surplus.",
            ExecutiveAnalyticsEngine.sanitizeGemmaNumericGlitches(
                "Yesterday's Rs. 1,7300.00 exceeded the Rs.1,1666.7 daily target with Rs. 1000,1839.898 surplus.",
                refCorpus
            )
        )
        assertEquals(
            "Spend was Rs. 1,730.00.",
            ExecutiveAnalyticsEngine.sanitizeGemmaNumericGlitches("Spend was Rs. 1,7300.00.")
        )
    }

    @Test
    fun deduplicatesEditedBankRowsByDateAmountBalanceAndPreservesTobaccoAlerts() {
        val rawDebit = listOf(
            listOf("Transaction Date", "Description", "Debit", "Credit", "Balance", "Category"),
            listOf("11/25/2026", "Mobile Recharge", "100", "", "80900.00", "Utilities & Subscriptions"),
            listOf("11/25/2026", "Sample Rum + Pilot Cigarrette", "720", "", "80180.00", "Other"),
            listOf("11/25/2026", "99887766", "100", "", "80900.00", ""),
            listOf("11/25/2026", "mmm", "720", "", "80180.00", ""),
            listOf("11/25/2026", "khaja", "100", "", "80080.00", "Food & Dining")
        )

        val bundle = DayBookParserAndHygiene.buildBundle(
            rawDebitRows = rawDebit,
            rawCreditRows = emptyList(),
            rawSsfRows = emptyList(),
            rawEarningsRows = emptyList(),
            abbreviations = DayBookParserAndHygiene.defaultAbbreviations(),
            syncedLabel = "Test"
        )

        assertEquals(3, bundle.transactions.size)
        assertEquals(2, bundle.hygieneReport.duplicatesRemoved)
        assertEquals(920.0, bundle.transactions.sumOf { it.debit }, 0.01)

        assertTrue(bundle.transactions.any { it.description == "Mobile Recharge" })
        assertTrue(bundle.transactions.any { it.description == "Sample Rum + Pilot Cigarrette" })
        assertFalse(bundle.transactions.any { it.description == "99887766" })
        assertFalse(bundle.transactions.any { it.description == "mmm" })

        val rumTx = bundle.transactions.first { it.description.contains("Rum") }
        assertEquals("Tobacco & Alcohol", rumTx.category)
        val foodTx = bundle.transactions.first { it.description == "khaja" }
        assertEquals("Food & Dining", foodTx.category)
    }
}
