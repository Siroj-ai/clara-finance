package com.personalsecretary.app.ai

import com.google.ai.edge.litertlm.OpenApiTool
import com.google.ai.edge.litertlm.ToolProvider
import com.google.ai.edge.litertlm.tool
import com.personalsecretary.app.data.AccountType
import com.personalsecretary.app.data.CashFlowForecastEngine
import com.personalsecretary.app.data.DayBookParserAndHygiene
import com.personalsecretary.app.data.EarningEntry
import com.personalsecretary.app.data.ExecutiveAnalyticsEngine
import com.personalsecretary.app.data.ExecutiveSnapshot
import com.personalsecretary.app.data.SecretaryDatabase
import com.personalsecretary.app.data.SecretaryProfile
import com.personalsecretary.app.data.SsfLoanPayoffPlanner
import com.personalsecretary.app.data.TransactionRecord
import com.personalsecretary.app.data.displayLabel
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

data class AdvisorToolParamSpec(
    val name: String,
    val type: String, // "string", "integer", "number", "boolean"
    val description: String,
    val enumValues: List<String> = emptyList(),
    val required: Boolean = false
)

data class AdvisorToolSpec(
    val name: String,
    val description: String,
    val friendlyStatus: String,
    val params: List<AdvisorToolParamSpec>,
    val requiresActionDelegate: Boolean = false,
    val requiresUserApproval: Boolean = false
) {
    fun toSchemaJsonObject(uppercaseTypes: Boolean): JsonObject = buildJsonObject {
        put("name", name)
        put("description", description)
        put("parameters", buildJsonObject {
            put("type", if (uppercaseTypes) "OBJECT" else "object")
            put("properties", buildJsonObject {
                params.forEach { p ->
                    put(p.name, buildJsonObject {
                        put("type", if (uppercaseTypes) p.type.uppercase(Locale.US) else p.type.lowercase(Locale.US))
                        put("description", p.description)
                        if (p.enumValues.isNotEmpty()) {
                            put("enum", buildJsonArray { p.enumValues.forEach { add(JsonPrimitive(it)) } })
                        }
                    })
                }
            })
            val req = params.filter { it.required }
            if (req.isNotEmpty()) {
                put("required", buildJsonArray { req.forEach { add(JsonPrimitive(it.name)) } })
            }
        })
    }
}

data class ExecutedAdvisorToolCall(
    val toolName: String,
    val argumentsJson: String,
    val resultJson: String
)

data class PendingAdvisorAction(
    val id: String,
    val toolName: String,
    val argumentsJson: String,
    val title: String,
    val summary: String,
    val createdAtMillis: Long = System.currentTimeMillis()
)

interface AdvisorActionDelegate {
    fun runReadOnlySql(sql: String, maxRows: Int): Result<SecretaryDatabase.SqlQueryTable>
    fun logTransaction(
        description: String,
        amount: Double,
        isDebit: Boolean,
        category: String,
        syncToGoogleSheet: Boolean
    ): Result<String>
    fun logTransaction(
        description: String,
        amount: Double,
        isDebit: Boolean,
        category: String,
        syncToGoogleSheet: Boolean,
        accountType: AccountType,
        fundingSource: String
    ): Result<String> = logTransaction(description, amount, isDebit, category, syncToGoogleSheet)
    fun saveExecutiveNote(note: String, replaceAll: Boolean): Result<String>
    fun syncDayBookNow(): Result<String>
}

/**
 * Deterministic local data & executive-action tool layer shared by:
 * 1. On-device LiteRT-LM (`OpenApiTool` via `ConversationConfig.tools`)
 * 2. Cloud Gemini API (`functionDeclarations` / `functionResponse`)
 * 3. OpenAI-compatible APIs (OpenAI, OpenRouter, Groq, local LAN Ollama/LM Studio)
 *
 * All financial math, SQL analytics, and real assistant actions execute locally on-device.
 */
class AdvisorToolBox(
    private val snapshot: ExecutiveSnapshot,
    private val profile: SecretaryProfile,
    private val transactions: List<TransactionRecord>,
    private val today: LocalDate = LocalDate.now(),
    private val actionDelegate: AdvisorActionDelegate? = null,
    private val onToolExecuting: (String) -> Unit = {},
    private val onApprovalRequested: (PendingAdvisorAction) -> Unit = {},
    private val earnings: List<EarningEntry> = emptyList()
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val executedLock = Any()
    private val executedHistory = mutableListOf<ExecutedAdvisorToolCall>()

    fun executedCalls(): List<ExecutedAdvisorToolCall> = synchronized(executedLock) {
        executedHistory.toList()
    }

    fun executedReferenceCorpus(): String = synchronized(executedLock) {
        executedHistory.joinToString("\n") { it.resultJson }
    }

    /**
     * Renders a clean, 100%-exact Markdown summary straight from locally executed tool outputs.
     * Used as an automatic safety fallback when an on-device quantized model corrupts digits while
     * narrating its own tool call.
     */
    fun formatExecutedCallsForUser(): String {
        val calls = executedCalls()
        if (calls.isEmpty()) return ""
        return buildString {
            appendLine("**Verified Local Tool Output**")
            for (call in calls) {
                val obj = runCatching { json.parseToJsonElement(call.resultJson).jsonObject }.getOrNull() ?: continue
                when (call.toolName) {
                    TOOL_QUERY_LEDGER_TOTALS -> {
                        val range = obj.str("date_range") ?: "synced ledger"
                        val scope = obj.str("account_scope") ?: "all accounts"
                        appendLine("• Scope: $scope ($range)")
                        obj.str("total_debit_formatted")?.let { amt ->
                            val cnt = obj.intVal("debit_entry_count") ?: 0
                            appendLine("• Total Debit: **$amt** across $cnt entries")
                        }
                        obj.str("total_credit_formatted")?.let { amt ->
                            val cnt = obj.intVal("credit_entry_count") ?: 0
                            appendLine("• Total Credit: **$amt** across $cnt entries")
                        }
                        obj.str("net_cash_flow_formatted")?.let { net ->
                            appendLine("• Net Cash Flow: **$net**")
                        }
                        val groups = obj["grouped_totals"] as? JsonArray
                        if (!groups.isNullOrEmpty()) {
                            groups.take(8).forEach { el ->
                                val g = el as? JsonObject ?: return@forEach
                                val name = g.str("group") ?: return@forEach
                                val tot = g.str("total_formatted") ?: return@forEach
                                val cnt = g.intVal("count") ?: 0
                                appendLine("  - $name: $tot ($cnt entries)")
                            }
                        }
                    }
                    TOOL_GET_BALANCE_SHEET -> {
                        obj.str("liquid_debit_balance_formatted")?.let { appendLine("• Liquid Debit Balance: **$it**") }
                        obj.str("credit_card_balance_formatted")?.let { appendLine("• Credit Card Balance: **$it**") }
                        obj.str("investable_surplus_formatted")?.let { appendLine("• Investable Surplus: **$it**") }
                        obj.str("active_month_expense_formatted")?.let { exp ->
                            val month = obj.str("active_month") ?: "active month"
                            appendLine("• $month Spend: **$exp**")
                        }
                        val gapCount = obj.intVal("balance_anomalies_count") ?: 0
                        if (gapCount > 0) {
                            appendLine("• Flagged Balance Gaps: $gapCount")
                        }
                    }
                    TOOL_GET_CASHFLOW_FORECAST -> {
                        obj.str("projected_month_end_spend_formatted")?.let {
                            appendLine("• Projected Month-End Spend: **$it**")
                        }
                        obj.str("projected_closing_balance_formatted")?.let {
                            appendLine("• Projected Month-End Balance: **$it**")
                        }
                        obj.str("projected_3m_balance_formatted")?.let {
                            appendLine("• 3-Month Projected Balance: **$it**")
                        }
                        obj.str("projected_6m_balance_formatted")?.let {
                            appendLine("• 6-Month Projected Balance: **$it**")
                        }
                        obj.str("affordability_verdict")?.let {
                            appendLine("• What-If Affordability: $it")
                        }
                    }
                    TOOL_GET_EARNINGS_ANALYSIS -> {
                        obj.str("avg_monthly_earned_formatted")?.let {
                            appendLine("• Avg Monthly Earned (Debit Card): **$it**")
                        }
                        obj.str("avg_monthly_salary_formatted")?.let {
                            appendLine("• Avg Salary: **$it**")
                        }
                        obj.str("avg_monthly_side_income_formatted")?.let {
                            appendLine("• Avg Side / Other Earned: **$it**")
                        }
                    }
                    TOOL_RUN_SQL_QUERY -> {
                        val cols = (obj["columns"] as? JsonArray)?.mapNotNull { runCatching { it.jsonPrimitive.content }.getOrNull() }.orEmpty()
                        val rows = obj["rows"] as? JsonArray
                        if (cols.isNotEmpty() && !rows.isNullOrEmpty()) {
                            rows.take(12).forEach { rowEl ->
                                val cells = (rowEl as? JsonArray)?.mapNotNull { runCatching { it.jsonPrimitive.content }.getOrNull() }.orEmpty()
                                val paired = cols.zip(cells).joinToString(" · ") { (k, v) -> "$k: $v" }
                                appendLine("• $paired")
                            }
                        } else {
                            obj.str("error")?.let { appendLine("• SQL note: $it") }
                                ?: appendLine("• SQL query returned 0 rows.")
                        }
                    }
                    else -> {
                        val msg = obj.str("message") ?: obj.str("status") ?: obj.str("error")
                        if (msg != null) {
                            appendLine("• $msg")
                        } else {
                            val pairs = obj.entries
                                .filter { (_, v) -> v is JsonPrimitive }
                                .take(6)
                                .joinToString(" · ") { (k, v) -> "$k: ${(v as JsonPrimitive).content}" }
                            if (pairs.isNotEmpty()) appendLine("• $pairs")
                        }
                    }
                }
            }
        }.trim()
    }

    private fun activeToolSpecs(): List<AdvisorToolSpec> =
        if (actionDelegate != null) TOOL_SPECS else TOOL_SPECS.filter { !it.requiresActionDelegate }

    fun toOpenApiToolSchemas(): List<String> = activeToolSpecs().map { spec ->
        spec.toSchemaJsonObject(uppercaseTypes = false).toString()
    }

    fun toLiteRtTools(): List<ToolProvider> = activeToolSpecs().map { spec ->
        val schemaJson = spec.toSchemaJsonObject(uppercaseTypes = false).toString()
        val openApiTool = object : OpenApiTool {
            override fun getToolDescriptionJsonString(): String = schemaJson

            override fun execute(paramsJsonString: String): String =
                executeTool(spec.name, paramsJsonString)
        }
        tool(openApiTool)
    }

    fun toGeminiFunctionDeclarations(): JsonArray = buildJsonArray {
        activeToolSpecs().forEach { spec ->
            add(spec.toSchemaJsonObject(uppercaseTypes = true))
        }
    }

    fun toOpenAiTools(): JsonArray = buildJsonArray {
        activeToolSpecs().forEach { spec ->
            add(buildJsonObject {
                put("type", "function")
                put("function", spec.toSchemaJsonObject(uppercaseTypes = false))
            })
        }
    }

    fun executeTool(name: String, rawArgsJson: String): String =
        executeToolInternal(name, rawArgsJson, approved = false)

    fun executeApprovedTool(name: String, rawArgsJson: String): String {
        val spec = TOOL_SPECS.firstOrNull { it.name == name }
        require(spec?.requiresUserApproval == true) { "This tool is not an approvable action." }
        return executeToolInternal(name, rawArgsJson, approved = true)
    }

    private fun executeToolInternal(name: String, rawArgsJson: String, approved: Boolean): String {
        val spec = TOOL_SPECS.firstOrNull { it.name == name }
        spec?.let {
            runCatching {
                onToolExecuting(if (it.requiresUserApproval && !approved) "Waiting for your approval..." else it.friendlyStatus)
            }
        }

        val args = parseArgsObject(rawArgsJson)
        if (spec?.requiresUserApproval == true && !approved) {
            val pending = buildPendingAdvisorAction(name, rawArgsJson, args)
            runCatching { onApprovalRequested(pending) }
            val resultStr = buildJsonObject {
                put("status", "confirmation_required")
                put("message", "No action was performed. The user must review and approve the pending action in the app.")
                put("action_id", pending.id)
            }.toString()
            synchronized(executedLock) {
                executedHistory += ExecutedAdvisorToolCall(name, rawArgsJson, resultStr)
            }
            return resultStr
        }

        val resultObj = runCatching {
            when (name) {
                TOOL_QUERY_LEDGER_TOTALS -> runQueryLedgerTotals(args)
                TOOL_SEARCH_TRANSACTIONS -> runSearchTransactions(args)
                TOOL_RUN_SQL_QUERY -> runReadOnlySqlTool(args)
                TOOL_GET_BALANCE_SHEET -> runGetBalanceSheet(args)
                TOOL_GET_SSF_PAYOFF_PLAN -> runGetSsfPayoffPlan(args)
                TOOL_GET_CASHFLOW_FORECAST -> runGetCashFlowForecast(args)
                TOOL_GET_EARNINGS_ANALYSIS -> runGetEarningsAnalysis()
                TOOL_LOG_TRANSACTION -> runLogTransaction(args)
                TOOL_REMEMBER_PREFERENCE -> runRememberPreference(args)
                TOOL_SYNC_DAY_BOOK -> runSyncDayBookNow()
                else -> buildJsonObject { put("error", "Unknown tool: $name") }
            }
        }.getOrElse { err ->
            buildJsonObject { put("error", err.localizedMessage ?: "Tool execution failed") }
        }

        val resultStr = resultObj.toString()
        synchronized(executedLock) {
            executedHistory += ExecutedAdvisorToolCall(
                toolName = name,
                argumentsJson = rawArgsJson,
                resultJson = resultStr
            )
        }
        return resultStr
    }

    private fun buildPendingAdvisorAction(name: String, rawArgs: String, args: JsonObject): PendingAdvisorAction {
        val (title, summary) = when (name) {
            TOOL_LOG_TRANSACTION -> {
                val acctRaw = (args.str("account_type") ?: "debit_card").lowercase(Locale.US)
                val acctType = parseAccountType(acctRaw)
                val fundingSrc = args.str("funding_source").orEmpty()
                val isWifeCash = acctType == AccountType.WIFE_CASH
                val type = if (isWifeCash) "DEBIT" else (args.str("type")?.uppercase(Locale.US) ?: "DEBIT")
                val amount = args.doubleVal("amount")?.takeIf(Double::isFinite)?.let {
                    "${profile.currencySymbol} ${"%.2f".format(Locale.US, it)}"
                } ?: "Amount not specified"
                "Log transaction" to buildString {
                    val description = args.str("description") ?: "No description"
                    append("${acctType.displayLabel(fundingSrc)} · $type · $amount\n$description")
                    val isDebit = isWifeCash || !type.equals("CREDIT", ignoreCase = true)
                    val category = args.str("category") ?: DayBookParserAndHygiene.inferCategory(
                        description,
                        if (isDebit) args.doubleVal("amount") ?: 0.0 else 0.0,
                        if (isDebit) 0.0 else args.doubleVal("amount") ?: 0.0
                    )
                    append("\nCategory: $category")
                    val wantsRemoteSync = if (acctType == AccountType.DEBIT) {
                        args.boolVal("sync_to_google_sheet", profile.appsScriptUrl.isNotBlank())
                    } else false
                    append(
                        when {
                            acctType != AccountType.DEBIT -> "\nSave locally only (keeps Debit Card sheet clean)"
                            wantsRemoteSync && profile.appsScriptUrl.isNotBlank() -> "\nAlso push to Google Sheets"
                            wantsRemoteSync -> "\nGoogle Sheets sync requested, but no Sheet endpoint is configured"
                            else -> "\nSave locally only"
                        }
                    )
                }
            }
            TOOL_REMEMBER_PREFERENCE -> "Save to Clara Memory" to (args.str("note") ?: "No note provided")
            TOOL_SYNC_DAY_BOOK -> "Sync Google Sheets Day Book" to "Refresh the local ledger from the connected Google Sheet."
            else -> "Approve assistant action" to "Review the requested change before it is applied."
        }
        return PendingAdvisorAction(
            id = java.util.UUID.randomUUID().toString(),
            toolName = name,
            argumentsJson = rawArgs,
            title = title,
            summary = summary
        )
    }

    private fun parseArgsObject(raw: String): JsonObject {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed == "{}") return JsonObject(emptyMap())
        return runCatching { json.parseToJsonElement(trimmed).jsonObject }.getOrDefault(JsonObject(emptyMap()))
    }

    private fun JsonObject.str(key: String): String? =
        this[key]?.let { el ->
            runCatching { el.jsonPrimitive.content.trim().takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) } }.getOrNull()
        }

    private fun JsonObject.intVal(key: String): Int? =
        this[key]?.let { el -> runCatching { el.jsonPrimitive.intOrNull ?: el.jsonPrimitive.doubleOrNull?.toInt() }.getOrNull() }

    private fun JsonObject.doubleVal(key: String): Double? =
        this[key]?.let { el -> runCatching { el.jsonPrimitive.doubleOrNull }.getOrNull() }

    private fun JsonObject.boolVal(key: String, default: Boolean): Boolean =
        this[key]?.let { el ->
            runCatching {
                el.jsonPrimitive.booleanOrNull
                    ?: el.jsonPrimitive.content.trim().lowercase(Locale.US).let {
                        when (it) {
                            "true", "1", "yes" -> true
                            "false", "0", "no" -> false
                            else -> null
                        }
                    }
            }.getOrNull()
        } ?: default

    private fun splitKeywords(raw: String?): List<String> =
        raw.orEmpty()
            .split(Regex("[,;|]+"))
            .map { it.trim().lowercase(Locale.US) }
            .filter { it.isNotEmpty() }

    private fun matchesTextTerms(text: String, terms: List<String>, requireAll: Boolean): Boolean {
        if (terms.isEmpty()) return true
        val lower = text.lowercase(Locale.US)
        return if (requireAll) {
            terms.all { lower.contains(it) }
        } else {
            terms.any { lower.contains(it) }
        }
    }

    private fun parseAccountType(raw: String?): AccountType = when (raw?.trim()?.lowercase(Locale.US)) {
        "credit", "credit_card" -> AccountType.CREDIT
        "siddhartha", "siddhartha_bank", "sbl" -> AccountType.SIDDHARTHA
        "myra", "myra_nabil", "daughter" -> AccountType.MYRA_NABIL
        "other_bank", "other", "wallet", "esewa", "khalti" -> AccountType.OTHER_BANK
        "wife_cash", "cash_wife", "wife", "pocket_cash" -> AccountType.WIFE_CASH
        "cash_wallet", "atm_cash", "cash" -> AccountType.CASH_WALLET
        "shop_credit", "khata", "udharo", "shop" -> AccountType.SHOP_CREDIT
        else -> AccountType.DEBIT
    }

    private fun matchesAccountScope(tx: TransactionRecord, scope: String): Boolean = when (scope) {
        "debit_card", "debit", "nabil" -> tx.accountType == AccountType.DEBIT
        "credit_card", "credit" -> tx.accountType == AccountType.CREDIT
        "siddhartha", "siddhartha_bank", "sbl" -> tx.accountType == AccountType.SIDDHARTHA
        "myra", "myra_nabil" -> tx.accountType == AccountType.MYRA_NABIL
        "other_bank", "other_banks" -> tx.accountType == AccountType.OTHER_BANK
        "wife_cash", "cash_wife" -> tx.accountType == AccountType.WIFE_CASH
        "cash_wallet", "atm_cash" -> tx.accountType == AccountType.CASH_WALLET
        "shop_credit", "khata", "udharo" -> tx.accountType == AccountType.SHOP_CREDIT
        else -> true
    }

    private fun runQueryLedgerTotals(args: JsonObject): JsonObject {
        val c = profile.currencySymbol
        val direction = (args.str("direction") ?: "debit").lowercase(Locale.US)
        val account = (args.str("account") ?: "all").lowercase(Locale.US)
        val startDate = args.str("start_date")
        val endDate = args.str("end_date")
        val categoryFilter = args.str("category")
        val includeTerms = splitKeywords(args.str("include_keywords"))
        val excludeTerms = splitKeywords(args.str("exclude_keywords"))
        val groupBy = (args.str("group_by") ?: "none").lowercase(Locale.US)
        val limitEntries = (args.intVal("limit_entries") ?: 5).coerceIn(0, 15)

        val validDates = transactions.mapNotNull { it.dateIso.takeIf { d -> d.length == 10 && d != "0000-00-00" } }
        val earliestLedger = validDates.minOrNull()
        val latestLedger = validDates.maxOrNull()

        data class MatchedItem(
            val dateIso: String,
            val accountType: AccountType,
            val fundingSource: String,
            val description: String,
            val category: String,
            val amount: Double,
            val isCredit: Boolean,
            val fromSplit: Boolean
        )

        val debitMatches = mutableListOf<MatchedItem>()
        val creditMatches = mutableListOf<MatchedItem>()
        var excludedRowCount = 0

        for (tx in transactions) {
            if (tx.dateIso.length != 10 || tx.dateIso == "0000-00-00") continue
            if (startDate != null && tx.dateIso < startDate) continue
            if (endDate != null && tx.dateIso > endDate) continue
            if (!matchesAccountScope(tx, account)) continue

            if ((direction == "debit" || direction == "both") && tx.debit > 0.0) {
                if (tx.hasSplits) {
                    for (part in tx.effectiveDebitParts()) {
                        val label = part.label.ifBlank { tx.normalizedDescription.ifBlank { tx.description } }
                        val searchable = "$label ${tx.normalizedDescription} ${tx.description} ${part.category} ${tx.fundingSource}"
                        if (categoryFilter != null && !part.category.contains(categoryFilter, ignoreCase = true)) continue
                        if (!matchesTextTerms(searchable, includeTerms, requireAll = true)) continue
                        if (excludeTerms.isNotEmpty() && matchesTextTerms(searchable, excludeTerms, requireAll = false)) {
                            excludedRowCount++
                            continue
                        }
                        debitMatches += MatchedItem(tx.dateIso, tx.accountType, tx.fundingSource, label, part.category, part.amount, isCredit = false, fromSplit = true)
                    }
                } else {
                    val label = tx.normalizedDescription.ifBlank { tx.description }
                    val searchable = "$label ${tx.description} ${tx.category} ${tx.fundingSource}"
                    if (categoryFilter == null || tx.category.contains(categoryFilter, ignoreCase = true)) {
                        if (matchesTextTerms(searchable, includeTerms, requireAll = true)) {
                            if (excludeTerms.isNotEmpty() && matchesTextTerms(searchable, excludeTerms, requireAll = false)) {
                                excludedRowCount++
                            } else {
                                debitMatches += MatchedItem(tx.dateIso, tx.accountType, tx.fundingSource, label, tx.category, tx.debit, isCredit = false, fromSplit = false)
                            }
                        }
                    }
                }
            }

            if ((direction == "credit" || direction == "both") && tx.credit > 0.0) {
                val label = tx.normalizedDescription.ifBlank { tx.description }
                val searchable = "$label ${tx.description} ${tx.category} ${tx.fundingSource}"
                if (categoryFilter == null || tx.category.contains(categoryFilter, ignoreCase = true)) {
                    if (matchesTextTerms(searchable, includeTerms, requireAll = true)) {
                        if (excludeTerms.isNotEmpty() && matchesTextTerms(searchable, excludeTerms, requireAll = false)) {
                            excludedRowCount++
                        } else {
                            creditMatches += MatchedItem(tx.dateIso, tx.accountType, tx.fundingSource, label, tx.category, tx.credit, isCredit = true, fromSplit = false)
                        }
                    }
                }
            }
        }

        val totalDebit = DayBookParserAndHygiene.round2(debitMatches.sumOf { it.amount })
        val totalCredit = DayBookParserAndHygiene.round2(creditMatches.sumOf { it.amount })
        val netFlow = DayBookParserAndHygiene.round2(totalCredit - totalDebit)

        val debitCardDebit = DayBookParserAndHygiene.round2(debitMatches.filter { it.accountType == AccountType.DEBIT }.sumOf { it.amount })
        val creditCardDebit = DayBookParserAndHygiene.round2(debitMatches.filter { it.accountType == AccountType.CREDIT }.sumOf { it.amount })
        val debitCardCredit = DayBookParserAndHygiene.round2(creditMatches.filter { it.accountType == AccountType.DEBIT }.sumOf { it.amount })
        val creditCardCredit = DayBookParserAndHygiene.round2(creditMatches.filter { it.accountType == AccountType.CREDIT }.sumOf { it.amount })

        val primaryPool = when (direction) {
            "credit" -> creditMatches
            "both" -> debitMatches + creditMatches
            else -> debitMatches
        }

        return buildJsonObject {
            put("currency", c)
            put("direction", direction)
            put("account_scope", account)
            put("ledger_earliest_date", earliestLedger ?: "")
            put("ledger_latest_date", latestLedger ?: "")
            if (startDate != null) put("start_date", startDate)
            if (endDate != null) put("end_date", endDate)
            if (categoryFilter != null) put("category_filter", categoryFilter)
            if (includeTerms.isNotEmpty()) put("include_keywords", includeTerms.joinToString(", "))
            if (excludeTerms.isNotEmpty()) {
                put("exclude_keywords", excludeTerms.joinToString(", "))
                put("excluded_matching_entries", excludedRowCount)
                if (excludeTerms.any { it.contains("ssf") }) {
                    put("ssf_sheet_excluded", true)
                }
            }
            if (direction == "debit" || direction == "both") {
                put("total_debit", totalDebit)
                put("total_debit_formatted", ExecutiveAnalyticsEngine.formatMoney(c, totalDebit))
                put("debit_entry_count", debitMatches.size)
                put("debit_card_debit_formatted", ExecutiveAnalyticsEngine.formatMoney(c, debitCardDebit))
                put("credit_card_debit_formatted", ExecutiveAnalyticsEngine.formatMoney(c, creditCardDebit))
            }
            if (direction == "credit" || direction == "both") {
                put("total_credit", totalCredit)
                put("total_credit_formatted", ExecutiveAnalyticsEngine.formatMoney(c, totalCredit))
                put("credit_entry_count", creditMatches.size)
                put("debit_card_credit_formatted", ExecutiveAnalyticsEngine.formatMoney(c, debitCardCredit))
                put("credit_card_credit_formatted", ExecutiveAnalyticsEngine.formatMoney(c, creditCardCredit))
            }
            if (direction == "both") {
                put("net_cash_flow", netFlow)
                put("net_cash_flow_formatted", ExecutiveAnalyticsEngine.formatSignedMoney(c, netFlow))
            }

            if (groupBy != "none") {
                val grouped = when (groupBy) {
                    "category" -> primaryPool.groupBy { it.category }
                    "month" -> primaryPool.groupBy { it.dateIso.take(7) }
                    "account" -> primaryPool.groupBy { it.accountType.displayLabel(it.fundingSource) }
                    else -> emptyMap()
                }
                put("grouped_totals", buildJsonArray {
                    grouped.entries
                        .map { (k, items) -> Triple(k, DayBookParserAndHygiene.round2(items.sumOf { it.amount }), items.size) }
                        .sortedByDescending { if (groupBy == "month") 0.0 else it.second }
                        .let { list -> if (groupBy == "month") list.sortedByDescending { it.first } else list }
                        .take(18)
                        .forEach { (key, sum, cnt) ->
                            add(buildJsonObject {
                                put("group", key)
                                put("total", sum)
                                put("total_formatted", ExecutiveAnalyticsEngine.formatMoney(c, sum))
                                put("count", cnt)
                            })
                        }
                })
            }

            if (limitEntries > 0) {
                put("sample_entries", buildJsonArray {
                    primaryPool.sortedByDescending { it.dateIso }.take(limitEntries).forEach { e ->
                        add(buildJsonObject {
                            put("date", e.dateIso)
                            put("account", e.accountType.displayLabel(e.fundingSource))
                            put("type", if (e.isCredit) "credit" else "debit")
                            put("description", e.description)
                            put("category", e.category)
                            put("amount", e.amount)
                            put("amount_formatted", ExecutiveAnalyticsEngine.formatMoney(c, e.amount))
                            if (e.fromSplit) put("from_split", true)
                        })
                    }
                })
            }
        }
    }

    private fun runSearchTransactions(args: JsonObject): JsonObject {
        val c = profile.currencySymbol
        val query = args.str("query")?.lowercase(Locale.US)
        val categoryFilter = args.str("category")
        val direction = (args.str("direction") ?: "both").lowercase(Locale.US)
        val account = (args.str("account") ?: "all").lowercase(Locale.US)
        val startDate = args.str("start_date")
        val endDate = args.str("end_date")
        val minAmount = args.doubleVal("min_amount")
        val maxAmount = args.doubleVal("max_amount")
        val excludeTerms = splitKeywords(args.str("exclude_keywords"))
        val sortBy = (args.str("sort_by") ?: "date_desc").lowercase(Locale.US)
        val limit = (args.intVal("limit") ?: 10).coerceIn(1, 20)

        data class RowHit(
            val dateIso: String,
            val account: String,
            val description: String,
            val category: String,
            val debit: Double,
            val credit: Double,
            val primaryAmount: Double
        )

        val hits = mutableListOf<RowHit>()
        for (tx in transactions) {
            if (tx.dateIso.length != 10 || tx.dateIso == "0000-00-00") continue
            if (startDate != null && tx.dateIso < startDate) continue
            if (endDate != null && tx.dateIso > endDate) continue
            if (!matchesAccountScope(tx, account)) continue
            if (direction == "debit" && tx.debit <= 0.0) continue
            if (direction == "credit" && tx.credit <= 0.0) continue

            val label = tx.normalizedDescription.ifBlank { tx.description }
            val splitDesc = if (tx.hasSplits) tx.splits.joinToString(" ") { "${it.label} ${it.category}" } else ""
            val searchable = "$label ${tx.description} ${tx.category} ${tx.fundingSource} $splitDesc".lowercase(Locale.US)

            if (query != null && !searchable.contains(query)) continue
            if (categoryFilter != null && !tx.category.contains(categoryFilter, ignoreCase = true) && !splitDesc.contains(categoryFilter, ignoreCase = true)) continue
            if (excludeTerms.isNotEmpty() && matchesTextTerms(searchable, excludeTerms, requireAll = false)) continue

            val primaryAmt = when (direction) {
                "debit" -> tx.debit
                "credit" -> tx.credit
                else -> maxOf(tx.debit, tx.credit)
            }
            if (minAmount != null && primaryAmt < minAmount) continue
            if (maxAmount != null && primaryAmt > maxAmount) continue

            hits += RowHit(
                dateIso = tx.dateIso,
                account = tx.accountType.displayLabel(tx.fundingSource),
                description = label,
                category = tx.category,
                debit = tx.debit,
                credit = tx.credit,
                primaryAmount = primaryAmt
            )
        }

        val sorted = when (sortBy) {
            "date_asc" -> hits.sortedBy { it.dateIso }
            "amount_desc" -> hits.sortedByDescending { it.primaryAmount }
            else -> hits.sortedByDescending { it.dateIso }
        }
        val totalMatchedAmount = DayBookParserAndHygiene.round2(hits.sumOf { it.primaryAmount })

        return buildJsonObject {
            put("currency", c)
            put("total_matches", hits.size)
            put("total_matched_amount", totalMatchedAmount)
            put("total_matched_amount_formatted", ExecutiveAnalyticsEngine.formatMoney(c, totalMatchedAmount))
            put("entries", buildJsonArray {
                sorted.take(limit).forEach { h ->
                    add(buildJsonObject {
                        put("date", h.dateIso)
                        put("account", h.account)
                        put("description", h.description)
                        put("category", h.category)
                        if (h.debit > 0.0) put("debit_formatted", ExecutiveAnalyticsEngine.formatMoney(c, h.debit))
                        if (h.credit > 0.0) put("credit_formatted", ExecutiveAnalyticsEngine.formatMoney(c, h.credit))
                    })
                }
            })
        }
    }

    private fun runGetBalanceSheet(args: JsonObject): JsonObject {
        val c = profile.currencySymbol
        val includeSsf = args.boolVal("include_ssf", default = true)
        return buildJsonObject {
            put("currency", c)
            put("as_of_date", today.format(DateTimeFormatter.ISO_LOCAL_DATE))
            put("liquid_debit_balance", snapshot.debitBalance)
            put("liquid_debit_balance_formatted", ExecutiveAnalyticsEngine.formatMoney(c, snapshot.debitBalance))
            put("siddhartha_bank_balance", snapshot.siddharthaBalance)
            put("siddhartha_bank_balance_formatted", ExecutiveAnalyticsEngine.formatMoney(c, snapshot.siddharthaBalance))
            put("myra_nabil_balance", snapshot.myraNabilBalance)
            put("myra_nabil_balance_formatted", ExecutiveAnalyticsEngine.formatMoney(c, snapshot.myraNabilBalance))
            put("cumulative_liquid_balance", snapshot.cumulativeLiquidBalance)
            put("cumulative_liquid_balance_formatted", ExecutiveAnalyticsEngine.formatMoney(c, snapshot.cumulativeLiquidBalance))
            put("true_spendable_cash", snapshot.trueSpendableCash)
            put("true_spendable_cash_formatted", ExecutiveAnalyticsEngine.formatMoney(c, snapshot.trueSpendableCash))
            put("ipo_active_hold_total", snapshot.ipoActiveHoldTotal)
            put("ipo_active_hold_total_formatted", ExecutiveAnalyticsEngine.formatMoney(c, snapshot.ipoActiveHoldTotal))
            put("ipo_allotted_portfolio_total", snapshot.ipoAllottedPortfolioTotal)
            put("ipo_allotted_portfolio_total_formatted", ExecutiveAnalyticsEngine.formatMoney(c, snapshot.ipoAllottedPortfolioTotal))
            put("client_payable_escrow_total", snapshot.clientPayableEscrowTotal)
            put("client_payable_escrow_total_formatted", ExecutiveAnalyticsEngine.formatMoney(c, snapshot.clientPayableEscrowTotal))
            put("client_net_margin_total", snapshot.clientNetMarginTotal)
            put("client_net_margin_total_formatted", ExecutiveAnalyticsEngine.formatMoney(c, snapshot.clientNetMarginTotal))
            put("client_net_margin_month_formatted", ExecutiveAnalyticsEngine.formatMoney(c, snapshot.clientNetMarginMonth))
            if (snapshot.activeIpoHolds.isNotEmpty()) {
                put("active_ipo_holds", buildJsonArray {
                    snapshot.activeIpoHolds.forEach { h ->
                        add(buildJsonObject {
                            put("company", h.companyName)
                            put("date", h.appliedDateIso)
                            put("hold_amount", h.holdAmount)
                            put("account", h.accountType.displayLabel())
                        })
                    }
                })
            }
            if (snapshot.clientDeals.isNotEmpty()) {
                put("client_deals", buildJsonArray {
                    snapshot.clientDeals.take(10).forEach { d ->
                        add(buildJsonObject {
                            put("client", d.clientName)
                            put("party", d.partyName)
                            put("status", d.status)
                            put("received", d.clientReceived)
                            put("payable_remaining", d.payableRemaining)
                            put("net_margin", d.realizedNetMargin)
                        })
                    }
                })
            }
            put("credit_card_balance", snapshot.creditCardBalance)
            put("credit_card_balance_formatted", ExecutiveAnalyticsEngine.formatMoney(c, snapshot.creditCardBalance))
            put("other_banks_balance", snapshot.otherBanksBalance)
            put("other_banks_balance_formatted", ExecutiveAnalyticsEngine.formatMoney(c, snapshot.otherBanksBalance))
            put("other_banks_month_spend_formatted", ExecutiveAnalyticsEngine.formatMoney(c, snapshot.otherBanksMonthSpend))
            put("cash_wallet_balance", snapshot.cashWalletBalance)
            put("cash_wallet_balance_formatted", ExecutiveAnalyticsEngine.formatMoney(c, snapshot.cashWalletBalance))
            put("cash_wallet_month_spend_formatted", ExecutiveAnalyticsEngine.formatMoney(c, snapshot.cashWalletMonthSpend))
            put("unpaid_shop_credit_total", snapshot.unpaidShopCreditTotal)
            put("unpaid_shop_credit_total_formatted", ExecutiveAnalyticsEngine.formatMoney(c, snapshot.unpaidShopCreditTotal))
            put("unpaid_shop_credit_by_shop", buildJsonArray {
                snapshot.unpaidShopCreditByShop.forEach { (shop, due) ->
                    add(buildJsonObject {
                        put("shop", shop)
                        put("due", due)
                        put("due_formatted", ExecutiveAnalyticsEngine.formatMoney(c, due))
                    })
                }
            })
            put("wife_cash_month_spend", snapshot.wifeCashMonthSpend)
            put("wife_cash_month_spend_formatted", ExecutiveAnalyticsEngine.formatMoney(c, snapshot.wifeCashMonthSpend))
            put("wife_cash_30d_spend_formatted", ExecutiveAnalyticsEngine.formatMoney(c, snapshot.wifeCash30dSpend))
            put("self_transfers_30d_excluded_formatted", ExecutiveAnalyticsEngine.formatMoney(c, snapshot.selfTransfer30d))
            put("investable_surplus", snapshot.investableSurplus)
            put("investable_surplus_formatted", ExecutiveAnalyticsEngine.formatMoney(c, snapshot.investableSurplus))
            put("active_month", snapshot.currentMonthKey)
            put("active_month_income_formatted", ExecutiveAnalyticsEngine.formatMoney(c, snapshot.currentMonthIncome))
            put("active_month_expense_formatted", ExecutiveAnalyticsEngine.formatMoney(c, snapshot.currentMonthExpense))
            put("monthly_budget_formatted", ExecutiveAnalyticsEngine.formatMoney(c, profile.monthlySpendBudget))
            put("budget_used_percent", snapshot.budgetUsedPercent)
            put("today_spend_formatted", ExecutiveAnalyticsEngine.formatMoney(c, snapshot.todaySpend))
            put("yesterday_spend_formatted", ExecutiveAnalyticsEngine.formatMoney(c, snapshot.yesterdaySpend))
            put("daily_cap_formatted", ExecutiveAnalyticsEngine.formatMoney(c, snapshot.dailyBudgetAllowance))
            put("avg_daily_spend_7d_formatted", ExecutiveAnalyticsEngine.formatMoney(c, snapshot.avgDailySpend7d))
            put("daily_burn_rate_30d_formatted", ExecutiveAnalyticsEngine.formatMoney(c, snapshot.dailyBurnRate30d))
            put("tobacco_alcohol_7d_formatted", ExecutiveAnalyticsEngine.formatMoney(c, snapshot.tobaccoAlcohol7d))
            put("tobacco_alcohol_30d_formatted", ExecutiveAnalyticsEngine.formatMoney(c, snapshot.tobaccoAlcohol30d))
            put("balance_anomalies_count", snapshot.hygieneReport.balanceAnomalies.size)
            put("balance_anomalies", buildJsonArray {
                snapshot.hygieneReport.balanceAnomalies.asReversed().forEach { anomaly ->
                    add(buildJsonObject {
                        put("date", anomaly.dateIso)
                        put("description", anomaly.description)
                        put("expected_balance", anomaly.expectedBalance)
                        put("expected_balance_formatted", ExecutiveAnalyticsEngine.formatMoney(c, anomaly.expectedBalance))
                        put("actual_balance", anomaly.actualBalance)
                        put("actual_balance_formatted", ExecutiveAnalyticsEngine.formatMoney(c, anomaly.actualBalance))
                        put("difference", anomaly.difference)
                        put("difference_formatted", ExecutiveAnalyticsEngine.formatSignedMoney(c, anomaly.difference))
                        put("likely_missing", if (anomaly.difference < 0.0) "debit" else "credit")
                    })
                }
            })
            put("uncategorized_recent_count", snapshot.uncategorizedRecentCount)
            if (includeSsf && snapshot.ssfSummary.refundableAmount > 0.0) {
                val ssf = snapshot.ssfSummary
                put("ssf_refundable_savings_formatted", ExecutiveAnalyticsEngine.formatMoney(c, ssf.refundableAmount))
                put("ssf_loan_total_due_formatted", ExecutiveAnalyticsEngine.formatMoney(c, ssf.totalDueAmount))
                put("ssf_net_equity_formatted", ExecutiveAnalyticsEngine.formatMoney(c, ssf.netEquity))
                put("combined_net_worth_estimate_formatted", ExecutiveAnalyticsEngine.formatMoney(c, snapshot.netWorthEstimate))
            }
        }
    }

    private fun runGetSsfPayoffPlan(args: JsonObject): JsonObject {
        val c = profile.currencySymbol
        val ssf = snapshot.ssfSummary
        val plan = snapshot.ssfPayoffPlan
        if (plan == null || ssf.totalDueAmount <= 0.0) {
            return buildJsonObject {
                put("status", "No active SSF Special Loan balance found in synced Day Book.")
                put("ssf_refundable_savings_formatted", ExecutiveAnalyticsEngine.formatMoney(c, ssf.refundableAmount))
            }
        }

        val targetMonths = args.intVal("target_months")
        val monthlyPayment = args.doubleVal("monthly_payment")
        val lumpSum = args.doubleVal("lump_sum")

        val custom = if (targetMonths != null || monthlyPayment != null || lumpSum != null) {
            val capacity = (snapshot.last30DaysIncome - snapshot.last30DaysExpense).coerceAtLeast(0.0)
            val req = SsfLoanPayoffPlanner.CustomQueryRequest(
                requestedMonths = targetMonths?.coerceIn(1, SsfLoanPayoffPlanner.MAX_TARGET_MONTHS),
                requestedMonthlyPayment = monthlyPayment?.takeIf { it > 0.0 },
                requestedLumpSum = lumpSum?.takeIf { it > 0.0 }
            )
            SsfLoanPayoffPlanner.evaluateCustomRequest(plan, req, c, capacity, today)
        } else null

        return buildJsonObject {
            put("currency", c)
            put("due_principal_formatted", ExecutiveAnalyticsEngine.formatMoney(c, ssf.duePrincipal))
            put("accrued_interest_formatted", ExecutiveAnalyticsEngine.formatMoney(c, ssf.accountInterest))
            put("total_due_formatted", ExecutiveAnalyticsEngine.formatMoney(c, ssf.totalDueAmount))
            put("ssf_net_equity_formatted", ExecutiveAnalyticsEngine.formatMoney(c, ssf.netEquity))
            put("annual_loan_rate_pct", plan.annualLoanRatePct)
            put("annual_savings_return_pct", plan.annualSavingsReturnPct)
            put("daily_interest_formatted", ExecutiveAnalyticsEngine.formatMoney(c, plan.dailyInterestNow))
            put("next_ashad_end_iso", plan.nextAshadEndIso)
            put("days_to_ashad_end", plan.daysToAshadEnd)
            put("projected_interest_by_ashad_formatted", ExecutiveAnalyticsEngine.formatMoney(c, plan.projectedInterestByAshadEnd))
            put("benchmarks", buildJsonArray {
                plan.scenarios.forEach { sc ->
                    add(buildJsonObject {
                        put("label", sc.label)
                        put("months", sc.months)
                        put("monthly_payment_formatted", ExecutiveAnalyticsEngine.formatMoney(c, sc.monthlyPayment))
                        put("payoff_date", sc.payoffDateLabel)
                        put("total_future_interest_formatted", ExecutiveAnalyticsEngine.formatMoney(c, sc.totalFutureInterest))
                        put("affordability", sc.affordabilityLabel)
                    })
                }
            })
            if (custom != null) {
                put("custom_plan", buildJsonObject {
                    put("title", custom.title)
                    put("duration", custom.durationLabel)
                    put("monthly_payment_formatted", ExecutiveAnalyticsEngine.formatMoney(c, custom.monthlyPayment))
                    put("payoff_date", custom.payoffDateLabel)
                    put("total_future_interest_formatted", ExecutiveAnalyticsEngine.formatMoney(c, custom.totalFutureInterest))
                    put("total_cash_outlay_formatted", ExecutiveAnalyticsEngine.formatMoney(c, custom.totalCashOutlay))
                    put("covers_monthly_interest", custom.coversMonthlyInterest)
                    put("ashad_payment_months", custom.ashadPaymentMonths)
                    put("projected_ashad_interest_formatted", ExecutiveAnalyticsEngine.formatMoney(c, custom.projectedAshadInterest))
                    put("covers_ashad_interest", custom.annualPaymentCoversAshadInterest)
                    put("affordability", custom.affordabilityLabel)
                    put("note", custom.note)
                })
            }
        }
    }

    private fun runReadOnlySqlTool(args: JsonObject): JsonObject {
        val delegate = actionDelegate
            ?: return buildJsonObject { put("error", "Direct SQL execution is not available in this context.") }
        val sql = args.str("sql")
            ?: return buildJsonObject { put("error", "Parameter 'sql' is required.") }
        val maxRows = (args.intVal("max_rows") ?: 30).coerceIn(1, 50)
        return delegate.runReadOnlySql(sql, maxRows).fold(
            onSuccess = { table ->
                buildJsonObject {
                    put("ok", true)
                    put("row_count", table.rows.size)
                    put("truncated", table.truncated)
                    put("columns", buildJsonArray { table.columns.forEach { add(JsonPrimitive(it)) } })
                    put("rows", buildJsonArray {
                        table.rows.forEach { row ->
                            add(buildJsonObject {
                                table.columns.forEachIndexed { idx, col ->
                                    put(col, row.getOrElse(idx) { "" })
                                }
                            })
                        }
                    })
                }
            },
            onFailure = { err ->
                buildJsonObject {
                    put("ok", false)
                    put("error", err.localizedMessage ?: "SQL query rejected or failed.")
                }
            }
        )
    }

    private fun runGetCashFlowForecast(args: JsonObject): JsonObject {
        val cur = profile.currencySymbol
        val forecast = snapshot.forecast ?: CashFlowForecastEngine.computeForecast(
            transactions = transactions,
            ssf = snapshot.ssfSummary,
            profile = profile,
            today = today
        ) ?: return buildJsonObject {
            put("available", false)
            put("message", "No synced Debit Card history found yet to compute a forecast.")
        }

        val m = forecast.monthEnd
        val hypothetical = args.doubleVal("hypothetical_expense")?.takeIf { it.isFinite() && it > 0.0 }
        val m3 = forecast.horizon6Months.getOrNull(2)
        val m6 = forecast.horizon6Months.lastOrNull()

        return buildJsonObject {
            put("available", true)
            put("as_of_date", forecast.asOfDateIso)
            put("confidence_level", forecast.confidenceLevel)
            put("historical_months_analyzed", forecast.historicalMonthsAnalyzed)
            put("month_key", m.monthKey)
            put("days_elapsed", m.daysElapsed)
            put("days_remaining", m.daysRemaining)
            put("spent_to_date", m.spentToDate)
            put("spent_to_date_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, m.spentToDate))
            put("expected_upcoming_bills", m.expectedUpcomingBills)
            put("expected_upcoming_bills_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, m.expectedUpcomingBills))
            put("projected_month_end_spend", m.projectedTotalSpend)
            put("projected_month_end_spend_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, m.projectedTotalSpend))
            put("projected_spend_low_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, m.projectedSpendLow))
            put("projected_spend_high_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, m.projectedSpendHigh))
            put("projected_budget_percent", m.projectedBudgetPercent)
            put("budget_variance", m.budgetVariance)
            put("budget_variance_formatted", ExecutiveAnalyticsEngine.formatSignedMoney(cur, m.budgetVariance))
            put("safe_daily_cap_remaining_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, m.safeDailyCapRemaining))
            put("weekday_avg_spend_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, m.weekdayAvgSpend))
            put("weekend_avg_spend_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, m.weekendAvgSpend))
            put("projected_closing_balance", m.projectedClosingDebitBalance)
            put("projected_closing_balance_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, m.projectedClosingDebitBalance))
            put("runway_months_at_current_burn", forecast.runwayMonthsAtCurrentBurn)
            put("projected_savings_3m", forecast.projectedSavings3m)
            put("projected_savings_3m_formatted", ExecutiveAnalyticsEngine.formatSignedMoney(cur, forecast.projectedSavings3m))
            put("projected_savings_6m", forecast.projectedSavings6m)
            put("projected_savings_6m_formatted", ExecutiveAnalyticsEngine.formatSignedMoney(cur, forecast.projectedSavings6m))
            put("wife_cash_month_spend_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.wifeCashMonthSpend))
            put("other_banks_balance_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.otherBanksBalance))
            put("cash_wallet_balance_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.cashWalletBalance))
            put("unpaid_shop_credit_total_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.unpaidShopCreditTotal))
            put("self_transfers_30d_excluded_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.selfTransfer30d))
            if (m3 != null) {
                put("projected_3m_balance_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, m3.projectedClosingBalance))
            }
            if (m6 != null) {
                put("projected_6m_balance_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, m6.projectedClosingBalance))
            }
            put("horizon_6_months", buildJsonArray {
                forecast.horizon6Months.forEach { h ->
                    add(buildJsonObject {
                        put("month", h.monthKey)
                        put("label", h.monthLabel)
                        put("projected_income_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, h.projectedIncome))
                        put("projected_expense_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, h.projectedExpense))
                        put("projected_net_formatted", ExecutiveAnalyticsEngine.formatSignedMoney(cur, h.projectedNet))
                        put("projected_closing_balance_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, h.projectedClosingBalance))
                    })
                }
            })
            put("category_drifts", buildJsonArray {
                forecast.categoryDrifts.take(5).forEach { d ->
                    add(buildJsonObject {
                        put("category", d.category)
                        put("current_month_projected_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, d.currentMonthProjected))
                        put("three_month_avg_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, d.threeMonthAverage))
                        put("drift_percent", d.driftPercent)
                    })
                }
            })
            put("upcoming_recurring", buildJsonArray {
                forecast.recurringItems.filter { !it.alreadyOccurredThisMonth }.take(6).forEach { r ->
                    add(buildJsonObject {
                        put("label", r.label)
                        put("type", if (r.isIncome) "income" else "bill")
                        put("typical_amount_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, r.typicalAmount))
                        put("typical_day_of_month", r.typicalDayOfMonth)
                    })
                }
            })
            if (hypothetical != null) {
                put("hypothetical_expense_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, hypothetical))
                put("affordability_verdict", CashFlowForecastEngine.evaluateAffordability(forecast, hypothetical, profile))
            }
        }
    }

    private fun runGetEarningsAnalysis(): JsonObject {
        val cur = profile.currencySymbol
        val forecast = snapshot.forecast ?: CashFlowForecastEngine.computeForecast(
            transactions = transactions,
            ssf = snapshot.ssfSummary,
            profile = profile,
            today = today
        ) ?: return buildJsonObject {
            put("available", false)
            put("message", "No Debit Card credit history found yet to analyze earnings.")
        }
        val e = forecast.earnings
        return buildJsonObject {
            put("available", true)
            put("source", "Debit Card credits (excluding loan disbursements, reversals, and internal transfers)")
            put("current_month_salary_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, e.currentMonthSalary))
            put("current_month_side_income_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, e.currentMonthSideIncome))
            put("current_month_other_credits_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, e.currentMonthOtherCredits))
            put("avg_monthly_salary", e.avgMonthlySalary)
            put("avg_monthly_salary_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, e.avgMonthlySalary))
            put("avg_monthly_side_income", e.avgMonthlySideIncome)
            put("avg_monthly_side_income_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, e.avgMonthlySideIncome))
            put("avg_monthly_earned", e.avgMonthlyEarnedIncome)
            put("avg_monthly_earned_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, e.avgMonthlyEarnedIncome))
            put("income_stability_score", e.incomeStabilityScore)
            put("income_trend_percent", e.incomeTrendPercent)
            put("salary_received_this_month", e.salaryReceivedThisMonth)
            e.expectedSalaryDayOfMonth?.let { put("expected_salary_day_of_month", it) }
            put("expected_remaining_income_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, e.expectedRemainingIncomeThisMonth))
            put("monthly_history", buildJsonArray {
                e.monthlyHistory.forEach { pt ->
                    add(buildJsonObject {
                        put("month", pt.monthKey)
                        put("salary_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, pt.salary))
                        put("side_income_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, pt.sideIncome))
                        put("other_credits_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, pt.otherCredits))
                        put("total_spent_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, pt.totalSpent))
                        put("net_earned_savings_formatted", ExecutiveAnalyticsEngine.formatSignedMoney(cur, pt.netEarnedSavings))
                    })
                }
            })
            put("top_income_sources", buildJsonArray {
                e.topSources.forEach { src ->
                    add(buildJsonObject {
                        put("label", src.label)
                        put("total_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, src.totalAmount))
                        put("count", src.count)
                        put("is_salary", src.isSalary)
                    })
                }
            })
            if (earnings.isNotEmpty()) {
                put("earnings_vs_salary_sheet_total_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.earningsTotal))
                put("earnings_vs_salary_sheet_entries", buildJsonArray {
                    earnings.forEach { entry ->
                        add(buildJsonObject {
                            put("month", entry.monthLabel)
                            put("source", entry.source)
                            put("amount", entry.amount)
                            put("amount_formatted", ExecutiveAnalyticsEngine.formatMoney(cur, entry.amount))
                        })
                    }
                })
            }
        }
    }

    private fun runLogTransaction(args: JsonObject): JsonObject {
        val delegate = actionDelegate
            ?: return buildJsonObject { put("error", "Logging transactions is unavailable in this context.") }
        val description = args.str("description")
            ?: return buildJsonObject { put("error", "Parameter 'description' is required.") }
        val amount = args.doubleVal("amount")
            ?: return buildJsonObject { put("error", "Parameter 'amount' must be a positive number.") }
        if (!amount.isFinite() || amount <= 0.0) {
            return buildJsonObject { put("error", "Parameter 'amount' must be greater than zero.") }
        }
        val acctType = parseAccountType(args.str("account_type"))
        val fundingSource = args.str("funding_source").orEmpty()
        val type = (args.str("type") ?: "debit").lowercase(Locale.US)
        val isDebit = if (acctType == AccountType.WIFE_CASH || acctType == AccountType.SHOP_CREDIT) true else (type != "credit")
        val category = args.str("category")
            ?: DayBookParserAndHygiene.inferCategory(description, if (isDebit) amount else 0.0, if (isDebit) 0.0 else amount)
        val syncRemote = if (acctType == AccountType.DEBIT) {
            args.boolVal("sync_to_google_sheet", default = profile.appsScriptUrl.isNotBlank())
        } else {
            false
        }
        return delegate.logTransaction(description, amount, isDebit, category, syncRemote, acctType, fundingSource).fold(
            onSuccess = { msg -> buildJsonObject { put("ok", true); put("message", msg) } },
            onFailure = { err -> buildJsonObject { put("ok", false); put("error", err.localizedMessage ?: "Could not log transaction.") } }
        )
    }

    private fun runRememberPreference(args: JsonObject): JsonObject {
        val delegate = actionDelegate
            ?: return buildJsonObject { put("error", "Executive memory is unavailable in this context.") }
        val note = args.str("note")
            ?: return buildJsonObject { put("error", "Parameter 'note' is required.") }
        val replaceAll = args.boolVal("replace_all", default = false)
        return delegate.saveExecutiveNote(note, replaceAll).fold(
            onSuccess = { msg -> buildJsonObject { put("ok", true); put("message", msg) } },
            onFailure = { err -> buildJsonObject { put("ok", false); put("error", err.localizedMessage ?: "Could not save note.") } }
        )
    }

    private fun runSyncDayBookNow(): JsonObject {
        val delegate = actionDelegate
            ?: return buildJsonObject { put("error", "Live Day Book sync is unavailable in this context.") }
        return delegate.syncDayBookNow().fold(
            onSuccess = { msg -> buildJsonObject { put("ok", true); put("message", msg) } },
            onFailure = { err -> buildJsonObject { put("ok", false); put("error", err.localizedMessage ?: "Day Book sync failed.") } }
        )
    }

    companion object {
        const val TOOL_QUERY_LEDGER_TOTALS = "query_ledger_totals"
        const val TOOL_SEARCH_TRANSACTIONS = "search_transactions"
        const val TOOL_RUN_SQL_QUERY = "run_sql_query"
        const val TOOL_GET_BALANCE_SHEET = "get_balance_sheet"
        const val TOOL_GET_SSF_PAYOFF_PLAN = "get_ssf_payoff_plan"
        const val TOOL_GET_CASHFLOW_FORECAST = "get_cashflow_forecast"
        const val TOOL_GET_EARNINGS_ANALYSIS = "get_earnings_analysis"
        const val TOOL_LOG_TRANSACTION = "log_expense_or_income"
        const val TOOL_REMEMBER_PREFERENCE = "remember_preference_or_note"
        const val TOOL_SYNC_DAY_BOOK = "sync_day_book_now"

        val TOOL_SPECS: List<AdvisorToolSpec> = listOf(
            AdvisorToolSpec(
                name = TOOL_QUERY_LEDGER_TOTALS,
                description = "Compute exact debit, credit, or combined totals, counts, and optional grouped subtotals from the full synced Day Book ledger (including split receipts). Supports date ranges, account scope, category filters, and include/exclude keywords (e.g., exclude_keywords='ssf' or 'loan').",
                friendlyStatus = "Querying Day Book ledger totals...",
                params = listOf(
                    AdvisorToolParamSpec("direction", "string", "Which cash-flow side to sum: 'debit' (outflows/spending), 'credit' (inflows/receipts), or 'both'. Default 'debit'.", listOf("debit", "credit", "both")),
                    AdvisorToolParamSpec("account", "string", "Account scope: 'all', 'debit_card', 'siddhartha', 'myra_nabil', 'credit_card', 'cash_wallet', 'shop_credit', 'other_bank', or 'wife_cash'. Default 'all'.", listOf("all", "debit_card", "siddhartha", "myra_nabil", "credit_card", "cash_wallet", "shop_credit", "other_bank", "wife_cash")),
                    AdvisorToolParamSpec("start_date", "string", "Optional inclusive start date in YYYY-MM-DD format. Omit for all-time start."),
                    AdvisorToolParamSpec("end_date", "string", "Optional inclusive end date in YYYY-MM-DD format. Omit for latest synced date."),
                    AdvisorToolParamSpec("category", "string", "Optional category substring filter (e.g. 'Salary & Income', 'Food & Dining', 'Alcohol', 'Cigarette', 'Transfers')."),
                    AdvisorToolParamSpec("include_keywords", "string", "Optional comma-separated keywords that MUST appear in transaction description, split item, or category."),
                    AdvisorToolParamSpec("exclude_keywords", "string", "Optional comma-separated keywords to EXCLUDE from description, split item, or category (e.g. 'ssf', 'loan,transfer')."),
                    AdvisorToolParamSpec("group_by", "string", "Optional grouping for subtotals: 'none', 'category', 'month', or 'account'. Default 'none'.", listOf("none", "category", "month", "account")),
                    AdvisorToolParamSpec("limit_entries", "integer", "Number of sample matching rows to include (0 to 15). Default 5.")
                )
            ),
            AdvisorToolSpec(
                name = TOOL_SEARCH_TRANSACTIONS,
                description = "Search and list individual transactions from the synced Day Book ledger with keyword, category, date, amount, and exclusion filters.",
                friendlyStatus = "Searching Day Book transactions...",
                params = listOf(
                    AdvisorToolParamSpec("query", "string", "Optional substring to match in description, split items, or category."),
                    AdvisorToolParamSpec("category", "string", "Optional category substring filter."),
                    AdvisorToolParamSpec("direction", "string", "Filter by 'debit', 'credit', or 'both'. Default 'both'.", listOf("debit", "credit", "both")),
                    AdvisorToolParamSpec("account", "string", "Filter by 'all', 'debit_card', 'siddhartha', 'myra_nabil', 'credit_card', 'cash_wallet', 'shop_credit', 'other_bank', or 'wife_cash'. Default 'all'.", listOf("all", "debit_card", "siddhartha", "myra_nabil", "credit_card", "cash_wallet", "shop_credit", "other_bank", "wife_cash")),
                    AdvisorToolParamSpec("start_date", "string", "Optional inclusive start date YYYY-MM-DD."),
                    AdvisorToolParamSpec("end_date", "string", "Optional inclusive end date YYYY-MM-DD."),
                    AdvisorToolParamSpec("min_amount", "number", "Optional minimum transaction amount."),
                    AdvisorToolParamSpec("max_amount", "number", "Optional maximum transaction amount."),
                    AdvisorToolParamSpec("exclude_keywords", "string", "Optional comma-separated keywords to exclude."),
                    AdvisorToolParamSpec("sort_by", "string", "Sort order: 'date_desc', 'date_asc', or 'amount_desc'. Default 'date_desc'.", listOf("date_desc", "date_asc", "amount_desc")),
                    AdvisorToolParamSpec("limit", "integer", "Max rows to return (1 to 20). Default 10.")
                )
            ),
            AdvisorToolSpec(
                name = TOOL_GET_BALANCE_SHEET,
                description = "Get current liquid debit balance, credit card balance, investable surplus, monthly budget usage, 7d/30d burn rates, full list of running-balance gaps/anomalies (dates, expected vs recorded balances, differences), and optional SSF net equity.",
                friendlyStatus = "Checking live balances & budget...",
                params = listOf(
                    AdvisorToolParamSpec("include_ssf", "boolean", "Whether to include SSF savings, loan, and combined net worth. Set false when user excludes SSF.")
                )
            ),
            AdvisorToolSpec(
                name = TOOL_GET_SSF_PAYOFF_PLAN,
                description = "Compute SSF Special Loan payoff benchmarks, Ashad-end interest clearance status, or a custom payoff scenario (by months, monthly payment, or lump sum).",
                friendlyStatus = "Calculating SSF payoff plan...",
                params = listOf(
                    AdvisorToolParamSpec("target_months", "integer", "Optional custom payoff horizon in months (1 to 180)."),
                    AdvisorToolParamSpec("monthly_payment", "number", "Optional custom monthly payment amount."),
                    AdvisorToolParamSpec("lump_sum", "number", "Optional upfront lump-sum payment amount.")
                )
            ),
            AdvisorToolSpec(
                name = TOOL_GET_CASHFLOW_FORECAST,
                description = "Get deterministic month-end spending & closing balance predictions, 3-to-6 month cash-flow & savings projections, cash runway months, category velocity drifts, upcoming recurring bills/income, and optional what-if purchase affordability.",
                friendlyStatus = "Computing cash-flow forecast...",
                params = listOf(
                    AdvisorToolParamSpec("hypothetical_expense", "number", "Optional one-time purchase amount to test affordability against projected month-end balance and emergency buffer.")
                )
            ),
            AdvisorToolSpec(
                name = TOOL_GET_EARNINGS_ANALYSIS,
                description = "Analyze historical salary vs side/other earned income inferred directly from Debit Card credits, including monthly earned vs spent history, stability score, growth trend, top income sources, and expected payday.",
                friendlyStatus = "Analyzing Debit Card earnings...",
                params = emptyList()
            ),
            AdvisorToolSpec(
                name = TOOL_RUN_SQL_QUERY,
                description = "Execute a safe read-only SQLite SELECT query for arbitrary ad-hoc financial analytics (aggregations, weekday/weekend splits, top merchants, monthly trends, custom exclusions). Allowed tables & columns: transactions(account_type ['DEBIT'|'SIDDHARTHA'|'MYRA_NABIL'|'CREDIT'|'CASH_WALLET'|'SHOP_CREDIT'|'OTHER_BANK'|'WIFE_CASH'], funding_source, settled_by_tx_id, deal_id, deal_role, date_iso ['YYYY-MM-DD'], description, normalized_description, debit, credit, balance, category, is_balance_anomaly), transaction_splits(tx_fingerprint, splits_json, updated_at). Filter out date_iso='0000-00-00' in financial queries.",
                friendlyStatus = "Running SQLite analytics query...",
                requiresActionDelegate = true,
                params = listOf(
                    AdvisorToolParamSpec("sql", "string", "Single read-only SQLite SELECT (or WITH ... SELECT) statement.", required = true),
                    AdvisorToolParamSpec("max_rows", "integer", "Optional row cap (1 to 50). Default 30.")
                )
            ),
            AdvisorToolSpec(
                name = TOOL_LOG_TRANSACTION,
                description = "Log a new expense (debit) or income/receipt (credit) into the local Day Book ledger and optionally push it to Google Sheets.",
                friendlyStatus = "Logging transaction to Day Book...",
                requiresActionDelegate = true,
                requiresUserApproval = true,
                params = listOf(
                    AdvisorToolParamSpec("description", "string", "Merchant or item description (e.g. 'Khaja & Coffee', 'Petrol').", required = true),
                    AdvisorToolParamSpec("amount", "number", "Positive transaction amount in the user's currency.", required = true),
                    AdvisorToolParamSpec("type", "string", "'debit' for expense/outflow, or 'credit' for income/inflow. Default 'debit'.", listOf("debit", "credit")),
                    AdvisorToolParamSpec("category", "string", "Optional category (e.g. 'Food & Dining', 'Groceries', 'Transportation', 'Alcohol', 'Cigarette', 'Utilities & Subscriptions', 'Healthcare', 'Transfers', 'Self Transfer', 'Salary & Income', 'Financial & Investments', 'Other')."),
                    AdvisorToolParamSpec("account_type", "string", "Funding account: 'debit_card' (primary Day Book), 'cash_wallet' (ATM cash in pocket), 'shop_credit' (unpaid shop khata/udharo), 'other_bank' (secondary bank/eSewa/Khalti), or 'wife_cash' (non-repayable cash from wife). Default 'debit_card'.", listOf("debit_card", "cash_wallet", "shop_credit", "other_bank", "wife_cash")),
                    AdvisorToolParamSpec("funding_source", "string", "Optional bank/wallet/shop name (e.g. 'Cash Wallet', 'Kirana', 'eSewa', 'Nabil')."),
                    AdvisorToolParamSpec("sync_to_google_sheet", "boolean", "Whether to also append this entry to Google Sheets via Apps Script (applies to debit_card only). Default true if configured.")
                )
            ),
            AdvisorToolSpec(
                name = TOOL_REMEMBER_PREFERENCE,
                description = "Save a persistent preference, rule, goal, or fact into the user's Clara Memory so you remember it across all future conversations.",
                friendlyStatus = "Saving to Clara Memory...",
                requiresActionDelegate = true,
                requiresUserApproval = true,
                params = listOf(
                    AdvisorToolParamSpec("note", "string", "Concise rule, preference, or standing instruction to remember permanently.", required = true),
                    AdvisorToolParamSpec("replace_all", "boolean", "If true, replaces existing notes; if false (default), appends cleanly.")
                )
            ),
            AdvisorToolSpec(
                name = TOOL_SYNC_DAY_BOOK,
                description = "Immediately pull the latest Google Sheets Day Book data via Apps Script and refresh local SQLite balances and transactions.",
                friendlyStatus = "Syncing live Google Sheets Day Book...",
                requiresActionDelegate = true,
                requiresUserApproval = true,
                params = emptyList()
            )
        )
    }
}
