package com.personalsecretary.app.data

internal fun legacyMentalCheckinCleanupStatements(oldVersion: Int): List<String> =
    if (oldVersion < 5) {
        listOf(
            "DROP INDEX IF EXISTS idx_checkins_ts",
            "DROP TABLE IF EXISTS mental_checkins"
        )
    } else {
        emptyList()
    }

internal fun legacyRemovedModulesCleanupStatements(oldVersion: Int): List<String> =
    if (oldVersion < 6) {
        listOf(
            "DROP INDEX IF EXISTS idx_tasks_due",
            "DROP TABLE IF EXISTS secretary_tasks",
            "DROP INDEX IF EXISTS idx_email_received",
            "DROP TABLE IF EXISTS email_alerts",
            "DROP TABLE IF EXISTS daily_steps",
            "DELETE FROM app_kv WHERE k IN ('hourly_steps_v1', 'health_vitals_v1', 'nepal_market_v1')"
        )
    } else {
        emptyList()
    }

internal fun fundingSourceMigrationStatements(oldVersion: Int): List<String> =
    if (oldVersion < 7) {
        listOf("ALTER TABLE transactions ADD COLUMN funding_source TEXT NOT NULL DEFAULT ''")
    } else {
        emptyList()
    }

internal fun settlementMigrationStatements(oldVersion: Int): List<String> =
    if (oldVersion < 8) {
        listOf("ALTER TABLE transactions ADD COLUMN settled_by_tx_id TEXT NOT NULL DEFAULT ''")
    } else {
        emptyList()
    }

internal fun clientDealsAndIpoMigrationStatements(oldVersion: Int): List<String> =
    if (oldVersion < 9) {
        listOf(
            "ALTER TABLE transactions ADD COLUMN deal_id TEXT NOT NULL DEFAULT ''",
            "ALTER TABLE transactions ADD COLUMN deal_role TEXT NOT NULL DEFAULT ''"
        )
    } else {
        emptyList()
    }

internal const val SYNCED_ACCOUNTS_DELETE_WHERE = "account_type IN ('DEBIT', 'CREDIT', 'SIDDHARTHA', 'MYRA_NABIL')"
