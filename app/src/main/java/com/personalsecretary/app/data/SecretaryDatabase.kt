package com.personalsecretary.app.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.personalsecretary.app.ai.ReadOnlySqlGuard
import com.personalsecretary.app.ai.SqlValidationResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class SecretaryDatabase(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    DB_NAME,
    null,
    DB_VERSION
) {
    private val profileSecretVault = ProfileSecretVault()
    @Volatile
    private var profileStorageWarning: String? = null
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE transactions (
                id TEXT PRIMARY KEY,
                account_type TEXT NOT NULL,
                date_iso TEXT NOT NULL,
                raw_date TEXT NOT NULL,
                description TEXT NOT NULL,
                normalized_description TEXT NOT NULL,
                debit REAL NOT NULL,
                credit REAL NOT NULL,
                balance REAL NOT NULL,
                category TEXT NOT NULL,
                auto_categorized INTEGER NOT NULL,
                is_balance_anomaly INTEGER NOT NULL,
                balance_diff REAL NOT NULL,
                sort_order INTEGER NOT NULL,
                splits_json TEXT NOT NULL DEFAULT '',
                funding_source TEXT NOT NULL DEFAULT '',
                settled_by_tx_id TEXT NOT NULL DEFAULT '',
                deal_id TEXT NOT NULL DEFAULT '',
                deal_role TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_tx_account_date ON transactions(account_type, date_iso)")
        createTransactionSplitsTable(db)

        db.execSQL(
            """
            CREATE TABLE chat_messages (
                id TEXT PRIMARY KEY,
                role TEXT NOT NULL,
                content TEXT NOT NULL,
                timestamp_millis INTEGER NOT NULL,
                engine_tag TEXT NOT NULL,
                tokens_per_sec REAL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_chat_ts ON chat_messages(timestamp_millis ASC)")

        db.execSQL(
            """
            CREATE TABLE app_kv (
                k TEXT PRIMARY KEY,
                v TEXT NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 4) {
            runCatching {
                db.execSQL("ALTER TABLE transactions ADD COLUMN splits_json TEXT NOT NULL DEFAULT ''")
            }
            createTransactionSplitsTable(db)
        }
        legacyMentalCheckinCleanupStatements(oldVersion).forEach(db::execSQL)
        legacyRemovedModulesCleanupStatements(oldVersion).forEach(db::execSQL)
        fundingSourceMigrationStatements(oldVersion).forEach { stmt ->
            runCatching { db.execSQL(stmt) }
        }
        settlementMigrationStatements(oldVersion).forEach { stmt ->
            runCatching { db.execSQL(stmt) }
        }
        clientDealsAndIpoMigrationStatements(oldVersion).forEach { stmt ->
            runCatching { db.execSQL(stmt) }
        }
    }

    private fun createTransactionSplitsTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS transaction_splits (
                tx_fingerprint TEXT PRIMARY KEY,
                splits_json TEXT NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    suspend fun saveProfile(profile: SecretaryProfile) = withContext(Dispatchers.IO) {
        val storedProfile = profile.copy(
            geminiApiKey = profileSecretVault.encrypt(profile.geminiApiKey),
            openAiApiKey = profileSecretVault.encrypt(profile.openAiApiKey),
            githubToken = profileSecretVault.encrypt(profile.githubToken)
        )
        putKv(KEY_PROFILE, json.encodeToString(storedProfile))
        profileStorageWarning = null
    }

    suspend fun loadProfile(): SecretaryProfile = withContext(Dispatchers.IO) {
        val raw = getKv(KEY_PROFILE) ?: return@withContext SecretaryProfile()
        val stored = runCatching { json.decodeFromString<SecretaryProfile>(raw) }.getOrDefault(SecretaryProfile())
        val restored = stored.copy(
            geminiApiKey = profileSecretVault.decryptIfEncrypted(stored.geminiApiKey),
            openAiApiKey = profileSecretVault.decryptIfEncrypted(stored.openAiApiKey),
            githubToken = profileSecretVault.decryptIfEncrypted(stored.githubToken)
        )
        val hasLegacyPlaintextSecret = listOf(stored.geminiApiKey, stored.openAiApiKey, stored.githubToken)
            .any { it.isNotBlank() && !profileSecretVault.isEncrypted(it) }
        if (hasLegacyPlaintextSecret) {
            // Keep the existing profile usable if Keystore is temporarily unavailable, and surface
            // that the legacy credentials could not yet be migrated.
            runCatching { saveProfile(restored) }.onFailure {
                profileStorageWarning = "Saved API credentials are still in legacy storage. Reopen Studio and save the profile to retry encryption."
            }
        }
        restored
    }

    fun consumeProfileStorageWarning(): String? {
        val warning = profileStorageWarning
        profileStorageWarning = null
        return warning
    }

    suspend fun saveLatestBriefing(text: String) = withContext(Dispatchers.IO) {
        putKv(KEY_LATEST_BRIEFING, text)
    }

    suspend fun loadLatestBriefing(): String = withContext(Dispatchers.IO) {
        getKv(KEY_LATEST_BRIEFING) ?: ""
    }

    suspend fun saveForecastReport(report: GeminiForecastReport) = withContext(Dispatchers.IO) {
        putKv(KEY_GEMINI_FORECAST, json.encodeToString(report))
    }

    suspend fun loadForecastReport(): GeminiForecastReport? = withContext(Dispatchers.IO) {
        val raw = getKv(KEY_GEMINI_FORECAST) ?: return@withContext null
        runCatching { json.decodeFromString<GeminiForecastReport>(raw) }.getOrNull()
    }

    suspend fun saveFinancialBundle(
        transactions: List<TransactionRecord>,
        ssf: SsfSummary,
        earnings: List<EarningEntry>,
        abbreviations: List<AbbreviationRule>,
        hygiene: FinancialHygieneReport,
        hasSplitItemsTab: Boolean = false
    ) = withContext(Dispatchers.IO) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            // Preserve local bulk split breakdowns across full Google Sheets sync refreshes
            val savedSplitsByFp = HashMap<String, List<TransactionSplitItem>>()
            db.rawQuery("SELECT tx_fingerprint, splits_json FROM transaction_splits", null).use { c ->
                while (c.moveToNext()) {
                    val fp = c.getString(0)
                    val raw = c.getString(1)
                    val parsed = decodeSplitsJson(raw)
                    if (parsed.isNotEmpty()) savedSplitsByFp[fp] = parsed
                }
            }

            // Preserve local settlement / ATM-transfer / Client-Deal link flags on synced bank rows across sync refreshes
            data class SavedTxMeta(val settledBy: String, val dealId: String, val dealRole: String)
            val savedMetaByFp = HashMap<String, SavedTxMeta>()
            db.rawQuery(
                "SELECT account_type, date_iso, debit, credit, balance, settled_by_tx_id, deal_id, deal_role FROM transactions WHERE account_type IN ('DEBIT','SIDDHARTHA','MYRA_NABIL') AND (settled_by_tx_id != '' OR deal_id != '' OR deal_role != '')",
                null
            ).use { c ->
                while (c.moveToNext()) {
                    val fp = "${c.getString(0)}|${c.getString(1)}|${Math.round(c.getDouble(2) * 100.0)}|${Math.round(c.getDouble(3) * 100.0)}|${Math.round(c.getDouble(4) * 100.0)}"
                    savedMetaByFp[fp] = SavedTxMeta(
                        settledBy = c.getString(5).orEmpty(),
                        dealId = c.getString(6).orEmpty(),
                        dealRole = c.getString(7).orEmpty()
                    )
                }
            }

            // Replace only Google-Sheets-synced accounts so local Cash Wallet, Shop Credit, Wife Cash & Other Bank entries survive syncs.
            db.delete("transactions", SYNCED_ACCOUNTS_DELETE_WHERE, null)
            transactions.forEachIndexed { index, tx ->
                val fp = tx.fingerprintKey()
                val effectiveSplits = when {
                    tx.splits.isNotEmpty() -> tx.splits
                    // When Google Sheets 'Split Items' tab is present, it is the single source of truth for Debit Card splits
                    hasSplitItemsTab && tx.accountType == AccountType.DEBIT -> emptyList()
                    else -> savedSplitsByFp[fp].orEmpty()
                }
                val splitsJsonStr = encodeSplitsJson(effectiveSplits)
                if (effectiveSplits.isNotEmpty()) {
                    val scv = ContentValues().apply {
                        put("tx_fingerprint", fp)
                        put("splits_json", splitsJsonStr)
                        put("updated_at", System.currentTimeMillis())
                    }
                    db.insertWithOnConflict("transaction_splits", null, scv, SQLiteDatabase.CONFLICT_REPLACE)
                } else if (hasSplitItemsTab && tx.accountType == AccountType.DEBIT) {
                    db.delete("transaction_splits", "tx_fingerprint = ?", arrayOf(fp))
                }
                val cv = ContentValues().apply {
                    put("id", tx.id)
                    put("account_type", tx.accountType.name)
                    put("date_iso", tx.dateIso)
                    put("raw_date", tx.rawDate)
                    put("description", tx.description)
                    put("normalized_description", tx.normalizedDescription)
                    put("debit", tx.debit)
                    put("credit", tx.credit)
                    put("balance", tx.balance)
                    put("category", tx.category)
                    put("auto_categorized", if (tx.autoCategorized) 1 else 0)
                    put("is_balance_anomaly", if (tx.isBalanceAnomaly) 1 else 0)
                    put("balance_diff", tx.balanceDiff)
                    put("sort_order", index)
                    put("splits_json", splitsJsonStr)
                    put("funding_source", tx.fundingSource)
                    val savedMeta = savedMetaByFp[fp]
                    put("settled_by_tx_id", tx.settledByTxId.ifBlank { savedMeta?.settledBy.orEmpty() })
                    put("deal_id", tx.dealId.ifBlank { savedMeta?.dealId.orEmpty() })
                    put("deal_role", tx.dealRole.ifBlank { savedMeta?.dealRole.orEmpty() })
                }
                db.insertWithOnConflict("transactions", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            }
            putKvTx(db, KEY_SSF, json.encodeToString(ssf))
            putKvTx(db, KEY_EARNINGS, json.encodeToString(earnings))
            putKvTx(db, KEY_ABBREV, json.encodeToString(abbreviations))
            putKvTx(db, KEY_HYGIENE, json.encodeToString(hygiene))
            putKvTx(db, KEY_LAST_DAYBOOK_SYNC_MS, System.currentTimeMillis().toString())
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    suspend fun loadLastDayBookSyncMillis(): Long = withContext(Dispatchers.IO) {
        getKv(KEY_LAST_DAYBOOK_SYNC_MS)?.toLongOrNull() ?: 0L
    }

    suspend fun appendSingleTransaction(tx: TransactionRecord) = withContext(Dispatchers.IO) {
        val db = writableDatabase
        val nextSort = db.rawQuery("SELECT COALESCE(MAX(sort_order), 0) + 1 FROM transactions", null).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
        val cv = ContentValues().apply {
            put("id", tx.id)
            put("account_type", tx.accountType.name)
            put("date_iso", tx.dateIso)
            put("raw_date", tx.rawDate)
            put("description", tx.description)
            put("normalized_description", tx.normalizedDescription)
            put("debit", tx.debit)
            put("credit", tx.credit)
            put("balance", tx.balance)
            put("category", tx.category)
            put("auto_categorized", if (tx.autoCategorized) 1 else 0)
            put("is_balance_anomaly", if (tx.isBalanceAnomaly) 1 else 0)
            put("balance_diff", tx.balanceDiff)
            put("sort_order", nextSort)
            put("splits_json", encodeSplitsJson(tx.splits))
            put("funding_source", tx.fundingSource)
            put("settled_by_tx_id", tx.settledByTxId)
            put("deal_id", tx.dealId)
            put("deal_role", tx.dealRole)
        }
        db.insertWithOnConflict("transactions", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        if (tx.splits.isNotEmpty()) {
            val scv = ContentValues().apply {
                put("tx_fingerprint", tx.fingerprintKey())
                put("splits_json", encodeSplitsJson(tx.splits))
                put("updated_at", System.currentTimeMillis())
            }
            db.insertWithOnConflict("transaction_splits", null, scv, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    suspend fun updateTransactionBalance(id: String, balance: Double) = withContext(Dispatchers.IO) {
        val values = ContentValues().apply { put("balance", balance) }
        writableDatabase.update("transactions", values, "id = ?", arrayOf(id))
    }

    suspend fun markTransactionsSettled(
        txIds: List<String>,
        settledByTxId: String
    ) = withContext(Dispatchers.IO) {
        if (txIds.isEmpty()) return@withContext
        val db = writableDatabase
        db.beginTransaction()
        try {
            val cv = ContentValues().apply { put("settled_by_tx_id", settledByTxId) }
            txIds.forEach { id ->
                db.update("transactions", cv, "id = ?", arrayOf(id))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    suspend fun updateTransactionDealLink(
        txId: String,
        dealId: String,
        dealRole: String,
        newCategory: String? = null
    ) = withContext(Dispatchers.IO) {
        val cv = ContentValues().apply {
            put("deal_id", dealId)
            put("deal_role", dealRole)
            if (dealId.isNotBlank()) {
                put("settled_by_tx_id", DayBookParserAndHygiene.FLAG_CLIENT_PASS_THROUGH)
            }
            if (!newCategory.isNullOrBlank()) {
                put("category", newCategory)
                put("auto_categorized", 0)
            }
        }
        writableDatabase.update("transactions", cv, "id = ?", arrayOf(txId))
    }

    suspend fun loadIpoHolds(): List<IpoHoldRecord> = withContext(Dispatchers.IO) {
        val raw = getKv(KEY_IPO_HOLDS) ?: return@withContext emptyList()
        runCatching { json.decodeFromString<List<IpoHoldRecord>>(raw) }.getOrDefault(emptyList())
    }

    suspend fun saveIpoHolds(holds: List<IpoHoldRecord>) = withContext(Dispatchers.IO) {
        putKv(KEY_IPO_HOLDS, json.encodeToString(holds))
    }

    suspend fun loadClientDeals(): List<ClientDealRecord> = withContext(Dispatchers.IO) {
        val raw = getKv(KEY_CLIENT_DEALS) ?: return@withContext emptyList()
        runCatching { json.decodeFromString<List<ClientDealRecord>>(raw) }.getOrDefault(emptyList())
    }

    suspend fun saveClientDeals(deals: List<ClientDealRecord>) = withContext(Dispatchers.IO) {
        putKv(KEY_CLIENT_DEALS, json.encodeToString(deals))
    }

    suspend fun updateTransactionDetails(
        txId: String,
        newDescription: String,
        newCategory: String,
        splits: List<TransactionSplitItem> = emptyList(),
        txFingerprint: String? = null
    ) = withContext(Dispatchers.IO) {
        val cleanDesc = DayBookParserAndHygiene.stripSplitTag(newDescription)
        val validSplits = splits.filter { it.amount > 0.0 }
        val splitsJsonStr = encodeSplitsJson(validSplits)
        val db = writableDatabase
        val cv = ContentValues().apply {
            put("description", cleanDesc)
            put("normalized_description", cleanDesc)
            put("category", newCategory.trim().ifBlank { "Uncategorized" })
            put("auto_categorized", 0)
            put("splits_json", splitsJsonStr)
        }
        db.update("transactions", cv, "id = ?", arrayOf(txId))
        if (!txFingerprint.isNullOrBlank()) {
            if (validSplits.isNotEmpty()) {
                val scv = ContentValues().apply {
                    put("tx_fingerprint", txFingerprint)
                    put("splits_json", splitsJsonStr)
                    put("updated_at", System.currentTimeMillis())
                }
                db.insertWithOnConflict("transaction_splits", null, scv, SQLiteDatabase.CONFLICT_REPLACE)
            } else {
                db.delete("transaction_splits", "tx_fingerprint = ?", arrayOf(txFingerprint))
            }
        }
    }

    /**
     * Re-applies upgraded categorization and deduplication rules to existing rows on app upgrades
     * without overwriting user-edited descriptions or custom non-generic categories.
     */
    suspend fun reclassifyUncategorizedTransactions(): Int = withContext(Dispatchers.IO) {
        val db = writableDatabase
        val updates = mutableListOf<Pair<String, String>>()
        val toDelete = mutableListOf<String>()
        val bestByDebitKey = HashMap<String, Triple<String, Int, String>>()

        db.rawQuery(
            "SELECT id, account_type, date_iso, description, normalized_description, debit, credit, balance, category, auto_categorized FROM transactions ORDER BY sort_order ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0)
                val acct = c.getString(1)
                val dateIso = c.getString(2)
                val desc = c.getString(3)
                val norm = c.getString(4).ifBlank { desc }
                val debit = c.getDouble(5)
                val credit = c.getDouble(6)
                val balance = c.getDouble(7)
                val cat = c.getString(8)
                val autoCategorized = c.getInt(9) != 0

                val debitDedupKey = if (acct == AccountType.DEBIT.name) {
                    DayBookParserAndHygiene.coldStartDebitDedupKey(id, dateIso, debit, credit, balance)
                } else null
                if (debitDedupKey != null) {
                    val key = debitDedupKey
                    val score = DayBookParserAndHygiene.rowRichnessScore(norm, cat)
                    val prev = bestByDebitKey[key]
                    if (prev != null) {
                        if (score > prev.second) {
                            toDelete += prev.first
                            bestByDebitKey[key] = Triple(id, score, cat)
                        } else {
                            toDelete += id
                            continue
                        }
                    } else {
                        bestByDebitKey[key] = Triple(id, score, cat)
                    }
                }

                val inferred = DayBookParserAndHygiene.inferCategory(norm, debit, credit)
                DayBookParserAndHygiene.reclassifiedCategoryOrNull(cat, inferred, autoCategorized)
                    ?.let { updates += id to it }
            }
        }
        if (updates.isEmpty() && toDelete.isEmpty()) return@withContext 0
        db.beginTransaction()
        try {
            toDelete.forEach { id ->
                db.delete("transactions", "id = ?", arrayOf(id))
            }
            updates.forEach { (id, category) ->
                if (id !in toDelete) {
                    val cv = ContentValues().apply {
                        put("category", category)
                        put("auto_categorized", 1)
                    }
                    db.update("transactions", cv, "id = ?", arrayOf(id))
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        updates.size + toDelete.size
    }

    suspend fun loadTransactions(): List<TransactionRecord> = withContext(Dispatchers.IO) {
        val out = mutableListOf<TransactionRecord>()
        readableDatabase.rawQuery(
            "SELECT id, account_type, date_iso, raw_date, description, normalized_description, debit, credit, balance, category, auto_categorized, is_balance_anomaly, balance_diff, splits_json, funding_source, settled_by_tx_id, deal_id, deal_role FROM transactions ORDER BY sort_order ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                out += TransactionRecord(
                    id = c.getString(0),
                    accountType = runCatching { AccountType.valueOf(c.getString(1)) }.getOrDefault(AccountType.DEBIT),
                    dateIso = c.getString(2),
                    rawDate = c.getString(3),
                    description = c.getString(4),
                    normalizedDescription = c.getString(5),
                    debit = c.getDouble(6),
                    credit = c.getDouble(7),
                    balance = c.getDouble(8),
                    category = c.getString(9),
                    autoCategorized = c.getInt(10) == 1,
                    isBalanceAnomaly = c.getInt(11) == 1,
                    balanceDiff = c.getDouble(12),
                    splits = decodeSplitsJson(c.getString(13)),
                    fundingSource = c.getString(14).orEmpty(),
                    settledByTxId = c.getString(15).orEmpty(),
                    dealId = c.getString(16).orEmpty(),
                    dealRole = c.getString(17).orEmpty()
                )
            }
        }
        out
    }

    private fun encodeSplitsJson(splits: List<TransactionSplitItem>): String {
        val valid = splits.filter { it.amount > 0.0 }
        return if (valid.isEmpty()) "" else json.encodeToString(valid)
    }

    private fun decodeSplitsJson(raw: String?): List<TransactionSplitItem> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<TransactionSplitItem>>(raw) }.getOrDefault(emptyList())
    }

    suspend fun loadSsfSummary(): SsfSummary = withContext(Dispatchers.IO) {
        val raw = getKv(KEY_SSF) ?: return@withContext SsfSummary()
        runCatching { json.decodeFromString<SsfSummary>(raw) }.getOrDefault(SsfSummary())
    }

    suspend fun loadEarnings(): List<EarningEntry> = withContext(Dispatchers.IO) {
        val raw = getKv(KEY_EARNINGS) ?: return@withContext emptyList()
        runCatching { json.decodeFromString<List<EarningEntry>>(raw) }.getOrDefault(emptyList())
    }

    suspend fun loadAbbreviations(): List<AbbreviationRule> = withContext(Dispatchers.IO) {
        val raw = getKv(KEY_ABBREV) ?: return@withContext emptyList()
        runCatching { json.decodeFromString<List<AbbreviationRule>>(raw) }.getOrDefault(emptyList())
    }

    suspend fun loadHygieneReport(): FinancialHygieneReport = withContext(Dispatchers.IO) {
        val raw = getKv(KEY_HYGIENE) ?: return@withContext FinancialHygieneReport()
        runCatching { json.decodeFromString<FinancialHygieneReport>(raw) }.getOrDefault(FinancialHygieneReport())
    }

    suspend fun saveChatMessage(message: ChatMessage) = withContext(Dispatchers.IO) {
        val cv = ContentValues().apply {
            put("id", message.id)
            put("role", message.role.name)
            put("content", message.content)
            put("timestamp_millis", message.timestampMillis)
            put("engine_tag", message.engineTag)
            if (message.tokensPerSec != null) put("tokens_per_sec", message.tokensPerSec) else putNull("tokens_per_sec")
        }
        writableDatabase.insertWithOnConflict("chat_messages", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    suspend fun loadChatMessages(limit: Int = 80): List<ChatMessage> = withContext(Dispatchers.IO) {
        val out = mutableListOf<ChatMessage>()
        readableDatabase.rawQuery(
            "SELECT id, role, content, timestamp_millis, engine_tag, tokens_per_sec FROM chat_messages ORDER BY timestamp_millis DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                out += ChatMessage(
                    id = c.getString(0),
                    role = runCatching { ChatRole.valueOf(c.getString(1)) }.getOrDefault(ChatRole.ASSISTANT),
                    content = c.getString(2),
                    timestampMillis = c.getLong(3),
                    engineTag = c.getString(4),
                    tokensPerSec = if (c.isNull(5)) null else c.getFloat(5)
                )
            }
        }
        out.reversed()
    }

    suspend fun clearChatHistory() = withContext(Dispatchers.IO) {
        writableDatabase.delete("chat_messages", null, null)
    }

    data class SqlQueryTable(
        val columns: List<String>,
        val rows: List<List<String>>,
        val truncated: Boolean
    )

    fun runReadOnlySelectQueryBlocking(rawSql: String, maxRows: Int = 50): Result<SqlQueryTable> {
        val validated = when (val check = ReadOnlySqlGuard.validate(rawSql)) {
            is SqlValidationResult.Allowed -> check.normalizedSql
            is SqlValidationResult.Rejected -> return Result.failure(IllegalArgumentException(check.reason))
        }
        val cap = maxRows.coerceIn(1, 50)
        return runCatching {
            readableDatabase.rawQuery(validated, null).use { cursor ->
                val cols = cursor.columnNames.toList()
                val outRows = mutableListOf<List<String>>()
                var truncated = false
                while (cursor.moveToNext()) {
                    if (outRows.size >= cap) {
                        truncated = true
                        break
                    }
                    val row = ArrayList<String>(cols.size)
                    for (i in cols.indices) {
                        row += when (cursor.getType(i)) {
                            Cursor.FIELD_TYPE_NULL -> ""
                            Cursor.FIELD_TYPE_INTEGER -> cursor.getLong(i).toString()
                            Cursor.FIELD_TYPE_FLOAT -> DayBookParserAndHygiene.round2(cursor.getDouble(i)).toString()
                            Cursor.FIELD_TYPE_STRING -> cursor.getString(i).orEmpty().take(160)
                            Cursor.FIELD_TYPE_BLOB -> "<blob>"
                            else -> cursor.getString(i).orEmpty().take(160)
                        }
                    }
                    outRows += row
                }
                SqlQueryTable(columns = cols, rows = outRows, truncated = truncated)
            }
        }
    }

    suspend fun getStringValue(key: String): String? = withContext(Dispatchers.IO) { getKv(key) }
    suspend fun putStringValue(key: String, value: String) = withContext(Dispatchers.IO) { putKv(key, value) }

    private fun getKv(key: String): String? {
        return readableDatabase.rawQuery("SELECT v FROM app_kv WHERE k = ?", arrayOf(key)).use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }

    private fun putKv(key: String, value: String) {
        putKvTx(writableDatabase, key, value)
    }

    private fun putKvTx(db: SQLiteDatabase, key: String, value: String) {
        val cv = ContentValues().apply {
            put("k", key)
            put("v", value)
        }
        db.insertWithOnConflict("app_kv", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    companion object {
        private const val DB_NAME = "clara_finance.db"
        private const val DB_VERSION = 9
        private const val KEY_PROFILE = "profile_v1"
        private const val KEY_SSF = "ssf_v1"
        private const val KEY_EARNINGS = "earnings_v1"
        private const val KEY_ABBREV = "abbrev_v1"
        private const val KEY_HYGIENE = "hygiene_v1"
        private const val KEY_LATEST_BRIEFING = "latest_briefing_v1"
        private const val KEY_GEMINI_FORECAST = "gemini_forecast_v1"
        private const val KEY_LAST_DAYBOOK_SYNC_MS = "last_daybook_sync_ms_v1"
        private const val KEY_IPO_HOLDS = "ipo_holds_v1"
        private const val KEY_CLIENT_DEALS = "client_deals_v1"
    }
}
