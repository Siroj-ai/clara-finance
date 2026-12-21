package com.personalsecretary.app

import com.personalsecretary.app.ai.DossierContextBudget
import com.personalsecretary.app.data.ExecutiveAnalyticsEngine
import com.personalsecretary.app.data.SYNCED_ACCOUNTS_DELETE_WHERE
import com.personalsecretary.app.data.clientDealsAndIpoMigrationStatements
import com.personalsecretary.app.data.fundingSourceMigrationStatements
import com.personalsecretary.app.data.isHighlightedSpendCategory
import com.personalsecretary.app.data.legacyMentalCheckinCleanupStatements
import com.personalsecretary.app.data.legacyRemovedModulesCleanupStatements
import com.personalsecretary.app.data.settlementMigrationStatements
import com.personalsecretary.app.media.isSupportedModelFileName
import com.personalsecretary.app.ui.FileUiMetadata
import com.personalsecretary.app.ui.inspectFilesForUi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Wave4RegressionTest {

    @Test
    fun spendHighlightCoversTobaccoAlcoholAndCigarettes() {
        assertTrue(isHighlightedSpendCategory("Tobacco & Alcohol"))
        assertTrue(isHighlightedSpendCategory("Alcohol"))
        assertTrue(isHighlightedSpendCategory("Cigarette"))
        assertFalse(isHighlightedSpendCategory("Food & Dining"))
    }

    @Test
    fun sanitizerRepairsAndGroundsConfiguredCurrencyTokens() {
        val cleaned = ExecutiveAnalyticsEngine.sanitizeGemmaNumericGlitches(
            raw = "Spend was $ 1,7300.00.",
            referenceText = "Verified amount: $ 1,730.00",
            strictReferenceGrounding = true,
            currencySymbol = "$"
        )
        assertTrue(cleaned.contains("$ 1,730.00"))
        assertFalse(cleaned.contains("1,7300.00"))

        val fabricated = ExecutiveAnalyticsEngine.sanitizeGemmaNumericGlitches(
            raw = "Spend was $ 99,999.00.",
            referenceText = "Verified amount: $ 1,730.00",
            strictReferenceGrounding = true,
            currencySymbol = "$"
        )
        assertFalse(fabricated.contains("$ 99,999.00"))
    }

    @Test
    fun modelImporterAndScannerShareLitertlmOnlyExtensionPolicy() {
        assertTrue(isSupportedModelFileName("gemma-4-E4B-it.litertlm"))
        assertTrue(isSupportedModelFileName("MODEL.LITERTLM"))
        assertFalse(isSupportedModelFileName("model.task"))
        assertFalse(isSupportedModelFileName("model.bin"))
    }

    @Test
    fun fileMetadataInspectionReportsPresentAndMissingFiles() = runTest {
        val dir = kotlin.io.path.createTempDirectory("wave4-file-metadata").toFile()
        try {
            val present = File(dir, "model.litertlm").apply { writeBytes(ByteArray(37)) }
            val missing = File(dir, "missing.litertlm")
            val metadata = inspectFilesForUi(setOf(present.absolutePath, missing.absolutePath))

            assertEquals(FileUiMetadata(exists = true, lengthBytes = 37L), metadata[present.absolutePath])
            assertEquals(FileUiMetadata(exists = false, lengthBytes = 0L), metadata[missing.absolutePath])
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun dossierBudgetPreservesLaterSectionHeadingsAndContent() {
        val oversized = buildString {
            appendLine("=== CLIENT FINANCIAL DOSSIER ===")
            appendLine("[1. FINANCIAL SUMMARY]")
            appendLine("FINANCIAL_SENTINEL ${"verbose ".repeat(1600)}")
            appendLine("[2. KEY FINANCIAL ALERTS]")
            appendLine("ALERT_SENTINEL")
        }

        val fitted = DossierContextBudget.fit(oversized, maxChars = 5200)
        assertTrue(fitted.length <= 5200)
        assertTrue(fitted.contains("=== CLIENT FINANCIAL DOSSIER ==="))
        assertTrue(fitted.contains("[2. KEY FINANCIAL ALERTS]"))
        assertTrue(fitted.contains("ALERT_SENTINEL"))
    }

    @Test
    fun dossierWaterFillingReusesShortSectionSpaceForFinancialSection() {
        val oversized = buildString {
            appendLine("=== CLIENT FINANCIAL DOSSIER ===")
            appendLine("[1. FINANCIAL HEALTH]")
            appendLine("FINANCIAL_START ${"financial ".repeat(1800)} FINANCIAL_END")
            appendLine("[2. KEY FINANCIAL ALERTS]")
            appendLine("ALERTS_COMPLETE")
        }

        val maxChars = 5200
        val fitted = DossierContextBudget.fit(oversized, maxChars)
        val financialSection = fitted.substringAfter("[1. FINANCIAL HEALTH]").substringBefore("[2. KEY FINANCIAL ALERTS]")

        assertEquals(maxChars, fitted.length)
        assertTrue(financialSection.contains("FINANCIAL_START"))
        assertTrue(financialSection.length > 5000)
        assertTrue(fitted.contains("ALERTS_COMPLETE"))
    }

    @Test
    fun dossierWaterFillingSharesRemainingSpaceAcrossMultipleLongSections() {
        val oversized = """
            [1. FINANCIAL]
            ${"A".repeat(2400)}
            [2. DETAILS]
            ${"B".repeat(2400)}
            [3. ALERTS]
            SHORT_SECTION_COMPLETE
        """.trimIndent()
        val fitted = DossierContextBudget.fit(oversized, maxChars = 900)
        val firstExcerpt = fitted.substringAfter("[1. FINANCIAL]\n")
            .substringBefore("\n[… section shortened …]")
        val secondExcerpt = fitted.substringAfter("[2. DETAILS]\n")
            .substringBefore("\n[… section shortened …]")

        assertTrue(fitted.length <= 900)
        assertTrue(fitted.contains("SHORT_SECTION_COMPLETE"))
        assertTrue(kotlin.math.abs(firstExcerpt.length - secondExcerpt.length) <= 1)
    }

    @Test
    fun legacySchemaCleanupDropsRemovedTablesOnlyDuringTargetUpgrades() {
        assertEquals(
            listOf("DROP INDEX IF EXISTS idx_checkins_ts", "DROP TABLE IF EXISTS mental_checkins"),
            legacyMentalCheckinCleanupStatements(oldVersion = 4)
        )
        assertTrue(legacyMentalCheckinCleanupStatements(oldVersion = 5).isEmpty())

        val v6Cleanup = legacyRemovedModulesCleanupStatements(oldVersion = 5)
        assertTrue(v6Cleanup.contains("DROP TABLE IF EXISTS secretary_tasks"))
        assertTrue(v6Cleanup.contains("DROP TABLE IF EXISTS email_alerts"))
        assertTrue(v6Cleanup.contains("DROP TABLE IF EXISTS daily_steps"))
        assertTrue(legacyRemovedModulesCleanupStatements(oldVersion = 6).isEmpty())

        assertEquals(
            listOf("ALTER TABLE transactions ADD COLUMN funding_source TEXT NOT NULL DEFAULT ''"),
            fundingSourceMigrationStatements(oldVersion = 6)
        )
        assertTrue(fundingSourceMigrationStatements(oldVersion = 7).isEmpty())

        assertEquals(
            listOf("ALTER TABLE transactions ADD COLUMN settled_by_tx_id TEXT NOT NULL DEFAULT ''"),
            settlementMigrationStatements(oldVersion = 7)
        )
        assertTrue(settlementMigrationStatements(oldVersion = 8).isEmpty())

        assertEquals(
            listOf(
                "ALTER TABLE transactions ADD COLUMN deal_id TEXT NOT NULL DEFAULT ''",
                "ALTER TABLE transactions ADD COLUMN deal_role TEXT NOT NULL DEFAULT ''"
            ),
            clientDealsAndIpoMigrationStatements(oldVersion = 8)
        )
        assertTrue(clientDealsAndIpoMigrationStatements(oldVersion = 9).isEmpty())
        assertEquals("account_type IN ('DEBIT', 'CREDIT', 'SIDDHARTHA', 'MYRA_NABIL')", SYNCED_ACCOUNTS_DELETE_WHERE)
    }
}
