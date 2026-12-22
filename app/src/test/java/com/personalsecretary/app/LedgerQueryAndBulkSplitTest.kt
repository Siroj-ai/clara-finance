package com.personalsecretary.app

import com.personalsecretary.app.data.AccountType
import com.personalsecretary.app.data.DayBookParserAndHygiene
import com.personalsecretary.app.data.ExecutiveAnalyticsEngine
import com.personalsecretary.app.data.FinancialHygieneReport
import com.personalsecretary.app.data.LedgerQueryEngine
import com.personalsecretary.app.data.SecretaryProfile
import com.personalsecretary.app.data.SsfSummary
import com.personalsecretary.app.data.TransactionRecord
import com.personalsecretary.app.data.TransactionSplitItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class LedgerQueryAndBulkSplitTest {

    private val today = LocalDate.of(2026, 11, 30)

    private fun sampleTransactions(): List<TransactionRecord> = listOf(
        // Last year (2025) transactions
        TransactionRecord(
            id = "tx_1",
            accountType = AccountType.DEBIT,
            dateIso = "2025-11-25",
            rawDate = "11/25/2025",
            description = "Cigarette pack",
            normalizedDescription = "Cigarette pack",
            debit = 300.0,
            credit = 0.0,
            balance = 50_000.0,
            category = "Tobacco & Alcohol"
        ),
        TransactionRecord(
            id = "tx_2",
            accountType = AccountType.DEBIT,
            dateIso = "2025-12-10",
            rawDate = "12/10/2025",
            description = "Rum bottle",
            normalizedDescription = "Rum bottle",
            debit = 1_200.0,
            credit = 0.0,
            balance = 48_800.0,
            category = "Tobacco & Alcohol"
        ),
        // Nov 2026 snacks + other food
        TransactionRecord(
            id = "tx_3",
            accountType = AccountType.DEBIT,
            dateIso = "2026-11-12",
            rawDate = "11/12/2026",
            description = "khaja",
            normalizedDescription = "khaja",
            debit = 120.0,
            credit = 0.0,
            balance = 48_680.0,
            category = "Food & Dining"
        ),
        TransactionRecord(
            id = "tx_4",
            accountType = AccountType.DEBIT,
            dateIso = "2026-11-18",
            rawDate = "11/18/2026",
            description = "Restaurant dinner",
            normalizedDescription = "Restaurant dinner",
            debit = 950.0,
            credit = 0.0,
            balance = 47_730.0,
            category = "Food & Dining"
        ),
        // Bulk mart purchase with itemized split breakdown (Groceries + Tobacco & Alcohol + khaja)
        TransactionRecord(
            id = "tx_5",
            accountType = AccountType.DEBIT,
            dateIso = "2026-11-24",
            rawDate = "11/24/2026",
            description = "Supermarket Bulk Run",
            normalizedDescription = "Supermarket Bulk Run",
            debit = 2_500.0,
            credit = 0.0,
            balance = 45_230.0,
            category = "Groceries",
            splits = listOf(
                TransactionSplitItem(label = "Rice & oil", category = "Groceries", amount = 1_400.0),
                TransactionSplitItem(label = "Beer & cigarettes", category = "Tobacco & Alcohol", amount = 650.0),
                TransactionSplitItem(label = "khaja snacks", category = "Food & Dining", amount = 250.0)
            )
        )
    )

    @Test
    fun answersItemAndMonthQueriesWithExactOnlyModeAndSplitPrecision() {
        val txns = sampleTransactions()

        // 1. Named item in November: matches tx_3 (120) + split item "khaja snacks" in tx_5 (250) = 370 (excludes dinner 950!)
        val res = LedgerQueryEngine.tryAnswerQuery(
            userQuery = "My spending For November month on the item named khaja",
            transactions = txns,
            currency = "Rs.",
            today = today
        )
        assertNotNull(res)
        res!!
        assertEquals(370.0, res.totalAmount, 0.01)
        assertEquals(2, res.entryCount)
        assertFalse(res.exactOnlyMode)
        assertTrue(res.verifiedDetailsBlock.contains("Rs. 370.00"))
        assertTrue(res.verifiedDetailsBlock.contains("[Split item]"))

        // 2. Exact-amount-only phrasing skips long commentary and produces concise exact answer
        val exactRes = LedgerQueryEngine.tryAnswerQuery(
            userQuery = "only tell me exact amount only not other details for the money spent in November for khaja",
            transactions = txns,
            currency = "Rs.",
            today = today
        )
        assertNotNull(exactRes)
        exactRes!!
        assertTrue(exactRes.exactOnlyMode)
        assertEquals(370.0, exactRes.totalAmount, 0.01)
        assertTrue(exactRes.conciseAnswer.contains("Rs. 370.00"))
    }

    @Test
    fun answersLastYearCompoundCigarettesAndAlcoholQueryWithCoverageNote() {
        val txns = sampleTransactions()

        // Last year (2025): 300 + 1200 = 1500, with explicit note that Day Book starts on 2025-11-25
        val res = LedgerQueryEngine.tryAnswerQuery(
            userQuery = "what was my spending on cigarettes and alcohol last year?",
            transactions = txns,
            currency = "Rs.",
            today = today
        )
        assertNotNull(res)
        res!!
        assertEquals(1_500.0, res.totalAmount, 0.01)
        assertEquals(2, res.entryCount)
        assertNotNull(res.coverageNote)
        assertTrue(res.coverageNote!!.contains("2025-11-25"))
        assertTrue(res.verifiedDetailsBlock.contains("Rs. 1,500.00"))
        // Comparison note includes 2026 YTD (which picks up the Rs. 650 split item!)
        assertNotNull(res.comparisonNote)
        assertTrue(res.comparisonNote!!.contains("Rs. 650.00"))
    }

    @Test
    fun encodesDecodesSplitTagsAndCreditsCategoriesInAnalytics() {
        val splits = listOf(
            TransactionSplitItem("Rice & oil", "Groceries", 1400.0),
            TransactionSplitItem("Beer & cigarettes", "Tobacco & Alcohol", 650.0),
            TransactionSplitItem("khaja snacks", "Food & Dining", 250.0)
        )
        val encoded = DayBookParserAndHygiene.encodeSplitDescription("Supermarket Bulk Run", splits)
        assertTrue(encoded.startsWith("Supermarket Bulk Run [Split:"))

        val (decodedBase, decodedSplits) = DayBookParserAndHygiene.extractSplitsFromDescription(encoded)
        assertEquals("Supermarket Bulk Run", decodedBase)
        assertEquals(3, decodedSplits.size)
        assertEquals("Tobacco & Alcohol", decodedSplits[1].category)
        assertEquals(650.0, decodedSplits[1].amount, 0.01)

        // Verify ExecutiveAnalyticsEngine allocates split amounts + unallocated remainder (200) to exact categories
        val txns = sampleTransactions()
        val snap = ExecutiveAnalyticsEngine.computeSnapshot(
            transactions = txns,
            ssf = SsfSummary(),
            earnings = emptyList(),
            hygiene = FinancialHygieneReport(),
            profile = SecretaryProfile(),
            today = today
        )
        // Tobacco & Alcohol 30d should reflect ONLY the Rs. 650 split item from Nov 24 (not the whole 2,500 bulk bill!)
        assertEquals(650.0, snap.tobaccoAlcohol30d, 0.01)
        // Groceries 30d should be 1,400 split + 200 unallocated remainder = 1,600!
        val groceries = snap.topCategories30d.first { it.category == "Groceries" }
        assertEquals(1_600.0, groceries.amount, 0.01)
        // Food & Dining 30d should be 120 + 950 + 250 = 1,320!
        val food = snap.topCategories30d.first { it.category == "Food & Dining" }
        assertEquals(1_320.0, food.amount, 0.01)
    }

    @Test
    fun cleansStrayGpuFp16ProseDecimalsAnd300DayStutters() {
        val raw = "Review 12026 YTD contributing to expenditure.000.0 total and that.17% of spend, over your 300-day average against daily cap.67 target.6.7. The current 3-day spending is high."
        val cleaned = ExecutiveAnalyticsEngine.sanitizeGemmaNumericGlitches(raw, "30-day spending breakdown")
        assertFalse("Should fix 12026: $cleaned", cleaned.contains("12026"))
        assertTrue("Expected 2026 in: $cleaned", cleaned.contains("2026"))
        assertFalse("Should strip .000.0: $cleaned", cleaned.contains(".000.0"))
        assertFalse("Should strip .17%: $cleaned", cleaned.contains("that.17%"))
        assertFalse("Should strip cap.67: $cleaned", cleaned.contains("cap.67"))
        assertFalse("Should fix 300-day: $cleaned", cleaned.contains("300-day"))
        assertTrue("Expected 30-day in: $cleaned", cleaned.contains("30-day"))
    }

    @Test
    fun strictReferenceGroundingBlocksHallucinatedOrMergedAmountsWhileKeepingVerifiedFigures() {
        val reference = "Exact Total: Rs. 1,500.00 across 2 entries | 2026 YTD: Rs. 650.00 | Daily Cap: Rs. 1,166.67"
        val hallucinated = "Your spending last year was Rs. 123,3900.00 across 111 entries, and your YTD is Rs. 650.00 (unverified Rs. 99,888.00) while daily cap is Rs. 1,1666.7."
        val cleaned = ExecutiveAnalyticsEngine.sanitizeGemmaNumericGlitches(
            raw = hallucinated,
            referenceText = reference,
            strictReferenceGrounding = true,
            isStreamingPartial = false
        )
        assertFalse("Should block Rs. 123,3900.00: $cleaned", cleaned.contains("123,3900"))
        assertFalse("Should block hallucinated 111 entries clause: $cleaned", cleaned.contains("111 entries"))
        assertFalse("Should block fabricated Rs. 99,888.00: $cleaned", cleaned.contains("99,888"))
        assertTrue("Should keep verified Rs. 650.00: $cleaned", cleaned.contains("Rs. 650.00"))
        assertTrue("Should snap FP16 stutter 1,1666.7 -> Rs. 1,166.67: $cleaned", cleaned.contains("Rs. 1,166.67"))
        assertTrue("Should phrase cleanly with verified figure reference: $cleaned", cleaned.contains("the verified figure above"))
    }

    @Test
    fun repairsGluedAndDroppedDigitIsoDatesAndStripsEchoedVerifiedHeader() {
        val reference = "Ledger Query — Salary & Income (All Time (since 2023-07-18)): Exact Total: Rs. 500,000.00"
        val garbled = """
            Verified Figures
            • Ledger Query — Salary & Income (All Time (since203-7-18)):
            • Data: Your synced Day Boo

            Executive Summary
            • Your income tracked since203-7-18 shows steady inflows.
        """.trimIndent()
        val cleaned = ExecutiveAnalyticsEngine.sanitizeGemmaNumericGlitches(
            raw = garbled,
            referenceText = reference,
            strictReferenceGrounding = true,
            isStreamingPartial = false
        )
        assertFalse("Should strip echoed Verified Figures block: $cleaned", cleaned.contains("Your synced Day Boo"))
        assertFalse("Should fix since203-7-18: $cleaned", cleaned.contains("since203-7-18"))
        assertTrue("Should snap to 'since 2023-07-18': $cleaned", cleaned.contains("since 2023-07-18"))
        assertTrue("Should keep Executive Summary: $cleaned", cleaned.contains("Executive Summary"))
    }

    @Test
    fun parsesSplitItemsTabByUniqueIdWithZeroCrossItemBleedAndCigaretteCategoryMatching() {
        val sampleBootstrapJson = """
            {
              "ok": true,
              "data": {
                "Debit Card": [
                  ["2026-11-20", "Sample Mart Rum + Cigarette Pack", 700, "", 50000, "Split", "TXN-0001", ""],
                  ["2026-11-22", "ACCOUNTFT:Bank Ref 9999", 450, "", 49550, "Cigarette", "TXN-0002", "Cigarette"],
                  ["2026-11-25", "Eggs & Beverage Combo", 800, "", 48750, "Split", "TXN-0003", ""]
                ],
                "Credit Card": [],
                "Social Security Fund": [],
                "Earnings vs Salary": [],
                "Abbreviations": [],
                "Split Items": [
                  ["TXN-0001", "2026-11-20", "Sample Mart Rum + Cigarette Pack", 700, "Rum Bottle", 550, "Alcohol", 700, "Balanced"],
                  ["TXN-0001", "2026-11-20", "Sample Mart Rum + Cigarette Pack", 700, "Cigarette Pack", 150, "Cigarette", 700, "Balanced"],
                  ["TXN-0003", "2026-11-25", "Eggs & Beverage Combo", 800, "Eggs Crate", 500, "Groceries", 800, "Balanced"],
                  ["TXN-0003", "2026-11-25", "Eggs & Beverage Combo", 800, "Mustang Drink", 300, "Alcohol", 800, "Balanced"]
                ]
              }
            }
        """.trimIndent()

        val bundle = DayBookParserAndHygiene.parseAppsScriptBootstrapJson(sampleBootstrapJson, "Split Tab Test")
        assertTrue("Expected hasSplitItemsTab=true", bundle.hasSplitItemsTab)
        assertEquals(3, bundle.transactions.size)
        assertEquals(2, bundle.transactions[0].splits.size)
        assertEquals(0, bundle.transactions[1].splits.size)
        assertEquals(2, bundle.transactions[2].splits.size)

        // 1. Cigarettes-only query: must include TXN-0001 cigarette split (150) + TXN-0002 manual Cigarette override (450) = 600,
        //    and must NOT falsely pull in Rum Bottle (550) from TXN-0001's parent description!
        val cigRes = LedgerQueryEngine.tryAnswerQuery(
            userQuery = "how much did I spend on cigarettes in November?",
            transactions = bundle.transactions,
            currency = "Rs.",
            today = today
        )
        assertNotNull(cigRes)
        assertEquals(600.0, cigRes!!.totalAmount, 0.01)
        assertEquals(2, cigRes.entryCount)

        // 2. Alcohol-only query: must include Rum Bottle (550) + Mustang Drink (300) = 850, NOT Cigarette Pack (150)!
        val alcRes = LedgerQueryEngine.tryAnswerQuery(
            userQuery = "how much did I spend on alcohol in November?",
            transactions = bundle.transactions,
            currency = "Rs.",
            today = today
        )
        assertNotNull(alcRes)
        assertEquals(850.0, alcRes!!.totalAmount, 0.01)
        assertEquals(2, alcRes.entryCount)

        // 3. Combined cigarettes and alcohol query: 550 + 150 + 450 + 300 = 1450 across 4 entries
        val bothRes = LedgerQueryEngine.tryAnswerQuery(
            userQuery = "how much did I spend on cigarettes and alcohol in November?",
            transactions = bundle.transactions,
            currency = "Rs.",
            today = today
        )
        assertNotNull(bothRes)
        assertEquals(1_450.0, bothRes!!.totalAmount, 0.01)
        assertEquals(4, bothRes.entryCount)

        // 4. Analytics snapshot allocates split categories cleanly with zero "Split" bucket and full Tobacco/Alcohol/Cigarette tracking
        val snap = ExecutiveAnalyticsEngine.computeSnapshot(
            transactions = bundle.transactions,
            ssf = SsfSummary(),
            earnings = emptyList(),
            hygiene = bundle.hygieneReport,
            profile = SecretaryProfile(),
            today = today
        )
        assertEquals(1_450.0, snap.tobaccoAlcohol30d, 0.01)
        assertFalse("Split label should not appear as a spending category bucket", snap.topCategories30d.any { it.category == "Split" })
        assertEquals(850.0, snap.topCategories30d.first { it.category == "Alcohol" }.amount, 0.01)
        assertEquals(600.0, snap.topCategories30d.first { it.category == "Cigarette" }.amount, 0.01)
        assertEquals(500.0, snap.topCategories30d.first { it.category == "Groceries" }.amount, 0.01)
    }

    @Test
    fun answersTotalSalaryBiggestSpendingsAndBiggestIncomeAccurately() {
        val txns = listOf(
            TransactionRecord(
                id = "sal_1", accountType = AccountType.DEBIT, dateIso = "2026-10-13", rawDate = "10/13/2026",
                description = "Salary - Ashoj 2083", normalizedDescription = "Salary - Ashoj 2083",
                debit = 0.0, credit = 109_469.24, balance = 110_000.0, category = "Salary & Income"
            ),
            TransactionRecord(
                id = "sal_2", accountType = AccountType.DEBIT, dateIso = "2026-12-20", rawDate = "12/20/2026",
                description = "Salary - Mangsir 2083", normalizedDescription = "Salary - Mangsir 2083",
                debit = 0.0, credit = 36_227.24, balance = 36_227.24, category = "Salary & Income"
            ),
            // Miscategorized SSF Gap Loan inside Salary & Income must NOT inflate salary total or biggest income!
            TransactionRecord(
                id = "ssf_loan", accountType = AccountType.DEBIT, dateIso = "2026-07-29", rawDate = "7/29/2026",
                description = "SSF:Gap Loan Payment", normalizedDescription = "SSF:Gap Loan Payment",
                debit = 0.0, credit = 51_300.69, balance = 63_842.53, category = "Salary & Income"
            ),
            TransactionRecord(
                id = "client_in", accountType = AccountType.DEBIT, dateIso = "2025-09-25", rawDate = "9/25/2025",
                description = "FON:IBFT:AMISHA", normalizedDescription = "FON:IBFT:AMISHA",
                debit = 0.0, credit = 156_628.0, balance = 160_000.0, category = "Transfers"
            ),
            TransactionRecord(
                id = "self_in", accountType = AccountType.DEBIT, dateIso = "2026-08-21", rawDate = "8/21/2026",
                description = "ACCOUNTFT:Siroj Gurung self", normalizedDescription = "ACCOUNTFT:Siroj Gurung self",
                debit = 0.0, credit = 199_992.0, balance = 200_000.0, category = "Transfers"
            ),
            TransactionRecord(
                id = "self_out", accountType = AccountType.DEBIT, dateIso = "2026-11-30", rawDate = "11/30/2026",
                description = "ACCOUNTFT:Siroj Gurung-Transfer", normalizedDescription = "ACCOUNTFT:Siroj Gurung-Transfer",
                debit = 147_158.0, credit = 0.0, balance = 5_000.0, category = "Self Transfer"
            ),
            TransactionRecord(
                id = "spend_big", accountType = AccountType.DEBIT, dateIso = "2024-02-20", rawDate = "2/20/2024",
                description = "Hotel Booking", normalizedDescription = "Hotel Booking",
                debit = 115_208.0, credit = 0.0, balance = 10_000.0, category = "Other"
            ),
            TransactionRecord(
                id = "spend_sbl", accountType = AccountType.SIDDHARTHA, dateIso = "2026-12-21", rawDate = "12/21/2026",
                description = "Green Leaves", normalizedDescription = "Green Leaves",
                debit = 6_000.0, credit = 0.0, balance = 1_161.71, category = "Food & Dining"
            )
        )

        // 1. "What is my total salary?" excludes miscategorized SSF Gap Loan (51,300.69)
        val salRes = LedgerQueryEngine.tryAnswerQuery("What is my total salary?", txns, "Rs.", LocalDate.of(2026, 12, 22))
        assertNotNull(salRes)
        assertEquals(2, salRes!!.entryCount)
        assertEquals(145_696.48, salRes.totalAmount, 0.01)

        // 2. "What are my biggest spendings?" ranks Hotel Booking (115,208) #1 and excludes Self Transfer (147,158)
        val spendRes = LedgerQueryEngine.tryAnswerQuery("What are my biggest spendings?", txns, "Rs.", LocalDate.of(2026, 12, 22))
        assertNotNull(spendRes)
        assertEquals(2, spendRes!!.entryCount)
        assertTrue("Expected Hotel Booking ranked #1: ${spendRes.verifiedDetailsBlock}", spendRes.verifiedDetailsBlock.contains("1. 2024-02-20: Hotel Booking — Rs. 115,208.00"))
        assertTrue("Expected Siddhartha tag on Green Leaves: ${spendRes.verifiedDetailsBlock}", spendRes.verifiedDetailsBlock.contains("[Siddhartha] Green Leaves — Rs. 6,000.00"))
        assertFalse("Self transfer must not appear in biggest spendings", spendRes.verifiedDetailsBlock.contains("147,158"))

        // 3. "What is my biggest income?" never returns Rs. 0.00; excludes self-transfer & SSF loan; highlights largest + largest salary
        val incRes = LedgerQueryEngine.tryAnswerQuery("What is my biggest income?", txns, "Rs.", LocalDate.of(2026, 12, 22))
        assertNotNull(incRes)
        assertTrue("Expected non-zero income matches", incRes!!.entryCount >= 3)
        assertTrue("Expected AMISHA (156,628) as largest inflow: ${incRes.verifiedDetailsBlock}", incRes.verifiedDetailsBlock.contains("Rs. 156,628.00"))
        assertTrue("Expected Ashoj salary (109,469.24) highlighted: ${incRes.verifiedDetailsBlock}", incRes.verifiedDetailsBlock.contains("Largest Salary Payout: Rs. 109,469.24"))
        assertFalse("Self transfer 199,992 must not appear in biggest income", incRes.verifiedDetailsBlock.contains("199,992"))

        // 4. Qualitative savings-tips questions must NOT be hijacked by pure ledger lookup
        val tipsRes = LedgerQueryEngine.tryAnswerQuery("Give me 2 tips to save money this month", txns, "Rs.", LocalDate.of(2026, 12, 22))
        assertEquals(null, tipsRes)
        assertFalse(LedgerQueryEngine.isPureFactualLookupRequest("Give me 2 tips to save money this month"))
    }
}
