package com.personalsecretary.app.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

data class ParsedDayBookBundle(
    val transactions: List<TransactionRecord>,
    val ssfSummary: SsfSummary,
    val earnings: List<EarningEntry>,
    val abbreviations: List<AbbreviationRule>,
    val hygieneReport: FinancialHygieneReport,
    val hasSplitItemsTab: Boolean = false,
    val detectedIpoHolds: List<IpoHoldRecord> = emptyList()
)

object DayBookParserAndHygiene {

    private enum class DateOrder { MONTH_FIRST, DAY_FIRST }

    internal fun reclassifiedCategoryOrNull(
        currentCategory: String,
        inferredCategory: String,
        autoCategorized: Boolean
    ): String? {
        val generic = currentCategory.isBlank() ||
            currentCategory.equals("Uncategorized", ignoreCase = true) ||
            currentCategory.equals("Other", ignoreCase = true)
        return inferredCategory.takeIf {
            autoCategorized && generic && !inferredCategory.equals(currentCategory, ignoreCase = true)
        }
    }

    internal fun coldStartDebitDedupKey(
        id: String,
        dateIso: String,
        debit: Double,
        credit: Double,
        balance: Double
    ): String? {
        if (id.startsWith("local_") || dateIso == "0000-00-00") return null
        return AccountType.DEBIT.name + "|" + dateIso + "|" +
            Math.round(debit * 100.0) + "|" + Math.round(credit * 100.0) + "|" +
            Math.round(balance * 100.0)
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val isoFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    private val splitBlockRegex = Regex("\\s*\\[Split:\\s*([^\\]]+)\\]\\s*$", RegexOption.IGNORE_CASE)
    private val splitPartRegex = Regex("^(.*?)\\s*\\(([^)]+)\\)\\s*([0-9,]+(?:\\.[0-9]+)?)$")

    fun stripSplitTag(rawDesc: String): String =
        rawDesc.replace(splitBlockRegex, "").trim()

    fun extractSplitsFromDescription(rawDesc: String): Pair<String, List<TransactionSplitItem>> {
        val m = splitBlockRegex.find(rawDesc) ?: return rawDesc.trim() to emptyList()
        val baseDesc = rawDesc.removeRange(m.range).trim()
        val body = m.groupValues[1]
        val items = body.split(";")
            .mapNotNull { part ->
                val trimmed = part.trim()
                val pm = splitPartRegex.find(trimmed) ?: return@mapNotNull null
                val label = pm.groupValues[1].trim()
                val cat = pm.groupValues[2].trim().ifBlank { "Other" }
                val amt = pm.groupValues[3].replace(",", "").toDoubleOrNull() ?: return@mapNotNull null
                if (amt <= 0.0) return@mapNotNull null
                TransactionSplitItem(label = label, category = cat, amount = round2(amt))
            }
        return baseDesc to items
    }

    fun encodeSplitDescription(baseDesc: String, splits: List<TransactionSplitItem>): String {
        val cleanBase = stripSplitTag(baseDesc)
        val valid = splits.filter { it.amount > 0.0 }
        if (valid.isEmpty()) return cleanBase
        val encodedParts = valid.joinToString("; ") { item ->
            val cleanLabel = item.label
                .replace("[", "")
                .replace("]", "")
                .replace(";", ",")
                .replace("(", "")
                .replace(")", "")
                .trim()
            val cleanCat = item.category
                .replace("[", "")
                .replace("]", "")
                .replace(";", ",")
                .replace("(", "")
                .replace(")", "")
                .trim()
                .ifBlank { "Other" }
            val amtStr = if (abs(item.amount - item.amount.toLong().toDouble()) < 0.005) {
                item.amount.toLong().toString()
            } else {
                String.format(Locale.US, "%.2f", item.amount)
            }
            if (cleanLabel.isNotBlank()) "$cleanLabel ($cleanCat) $amtStr" else "($cleanCat) $amtStr"
        }
        return if (cleanBase.isNotBlank()) "$cleanBase [Split: $encodedParts]" else "[Split: $encodedParts]"
    }

    fun stripBomAndWhitespace(raw: String): String =
        raw.trimStart('\uFEFF', ' ', '\t', '\r', '\n')

    fun looksLikeJson(raw: String): Boolean =
        stripBomAndWhitespace(raw).startsWith("{")

    fun parseAppsScriptBootstrapJson(rawJson: String, syncedLabel: String): ParsedDayBookBundle {
        val cleanJson = stripBomAndWhitespace(rawJson)
        val root = json.parseToJsonElement(cleanJson).jsonObject
        val ok = (root["ok"] as? JsonPrimitive)?.booleanOrNull ?: true
        if (!ok) {
            val err = (root["error"] as? JsonPrimitive)?.contentOrNull ?: "Apps Script returned ok=false"
            throw IllegalStateException(err)
        }
        val dataObj = (root["data"] as? JsonObject) ?: root

        val rawAbbrev = extractRows(dataObj["Abbreviations"])
        val abbreviations = parseAbbreviations(rawAbbrev)

        val rawDebit = extractRows(dataObj["Debit Card"])
        val rawCredit = extractRows(dataObj["Credit Card"])
        val rawSiddhartha = extractRows(dataObj["Siddhartha Bank"])
        val rawMyra = extractRows(dataObj["Myra (Nabil)"])
        val rawSsf = extractRows(dataObj["Social Security Fund"])
        val rawEarnings = extractRows(dataObj["Earnings vs Salary"])
        val hasSplitItemsTab = dataObj.containsKey("Split Items")
        val rawSplitItems = extractRows(dataObj["Split Items"])

        return buildBundle(
            rawDebitRows = rawDebit,
            rawCreditRows = rawCredit,
            rawSsfRows = rawSsf,
            rawEarningsRows = rawEarnings,
            abbreviations = abbreviations,
            syncedLabel = syncedLabel,
            rawSplitItemRows = rawSplitItems,
            hasSplitItemsTab = hasSplitItemsTab,
            rawSiddharthaRows = rawSiddhartha,
            rawMyraRows = rawMyra
        )
    }

    fun parseCsvOrTsvDebitSheet(rawText: String, syncedLabel: String): ParsedDayBookBundle {
        val lines = rawText.trimStart('\uFEFF').lines().filter { it.isNotBlank() }
        val isTsv = lines.firstOrNull()?.contains('\t') == true
        val rows = lines.map { line ->
            if (isTsv) line.split('\t').map { it.trim() } else parseCsvLine(line)
        }
        return buildBundle(
            rawDebitRows = rows,
            rawCreditRows = emptyList(),
            rawSsfRows = emptyList(),
            rawEarningsRows = emptyList(),
            abbreviations = defaultAbbreviations(),
            syncedLabel = syncedLabel
        )
    }

    fun buildBundle(
        rawDebitRows: List<List<String>>,
        rawCreditRows: List<List<String>>,
        rawSsfRows: List<List<String>>,
        rawEarningsRows: List<List<String>>,
        abbreviations: List<AbbreviationRule>,
        syncedLabel: String,
        rawSplitItemRows: List<List<String>> = emptyList(),
        hasSplitItemsTab: Boolean = false,
        rawSiddharthaRows: List<List<String>> = emptyList(),
        rawMyraRows: List<List<String>> = emptyList()
    ): ParsedDayBookBundle {
        val activeAbbrev = abbreviations.ifEmpty { defaultAbbreviations() }
        val splitsByUniqueId = parseSplitItemsSheet(rawSplitItemRows)

        val myraResult = cleanAndDeduplicateRows(rawMyraRows, AccountType.MYRA_NABIL, activeAbbrev)
        val myraOverlapKeys = myraResult.records
            .map { "${it.dateIso}|${toCents(it.debit)}|${toCents(it.credit)}|${toCents(it.balance)}" }
            .toHashSet()

        val debitResult = cleanAndDeduplicateRows(
            rows = rawDebitRows,
            accountType = AccountType.DEBIT,
            abbreviations = activeAbbrev,
            splitsByUniqueId = splitsByUniqueId,
            excludeSignatureKeys = myraOverlapKeys
        )
        val creditResult = cleanAndDeduplicateRows(rawCreditRows, AccountType.CREDIT, activeAbbrev)
        val siddharthaResult = cleanAndDeduplicateRows(rawSiddharthaRows, AccountType.SIDDHARTHA, activeAbbrev)

        val pairedBankTxns = pairCrossBankSelfTransfers(
            debitResult.records + siddharthaResult.records + myraResult.records
        )

        val ssf = parseSsf(rawSsfRows)
        val earnings = parseEarnings(rawEarningsRows)
        val combinedAnomalies = (debitResult.anomalies + myraResult.anomalies).takeLast(12)
        val detectedHolds = deduplicateDetectedIpoHolds(debitResult.detectedIpoHolds + myraResult.detectedIpoHolds)

        val hygiene = FinancialHygieneReport(
            rawDebitRows = debitResult.rawRowCount,
            uniqueDebitRows = debitResult.records.size,
            duplicatesRemoved = debitResult.duplicatesRemoved + siddharthaResult.duplicatesRemoved + myraResult.duplicatesRemoved,
            autoCategorizedCount = debitResult.autoCategorizedCount + siddharthaResult.autoCategorizedCount + myraResult.autoCategorizedCount,
            balanceAnomalies = combinedAnomalies,
            ssfRefErrorFixedLocally = ssf.refErrorDetected,
            lastSyncedLabel = syncedLabel
        )

        return ParsedDayBookBundle(
            transactions = pairedBankTxns + creditResult.records,
            ssfSummary = ssf,
            earnings = earnings,
            abbreviations = activeAbbrev,
            hygieneReport = hygiene,
            hasSplitItemsTab = hasSplitItemsTab,
            detectedIpoHolds = detectedHolds
        )
    }

    /**
     * Parses rows from the Google Sheets 'Split Items' tab:
     * [Unique ID, Transaction Date, Original Description, Original Debit, Item Description, Item Amount, Category, Split Total, Variance / Status]
     */
    fun parseSplitItemsSheet(rows: List<List<String>>): Map<String, List<TransactionSplitItem>> {
        if (rows.isEmpty()) return emptyMap()
        val grouped = LinkedHashMap<String, MutableList<TransactionSplitItem>>()
        for (row in rows) {
            if (row.size < 6) continue
            val uid = row[0].trim()
            if (uid.isEmpty() || uid.equals("Unique ID", ignoreCase = true)) continue
            val itemAmount = parseMoney(row.getOrNull(5))
            if (itemAmount <= 0.0) continue
            val rawLabel = row.getOrNull(4)?.trim().orEmpty()
                .replace("Cigarrette", "Cigarette", ignoreCase = true)
            val rawCat = row.getOrNull(6)?.trim().orEmpty()
                .replace("Cigarrette", "Cigarette", ignoreCase = true)
                .ifBlank { "Other" }
            val key = uid.uppercase(Locale.US)
            grouped.getOrPut(key) { mutableListOf() }.add(
                TransactionSplitItem(
                    label = rawLabel.ifBlank { rawCat },
                    category = rawCat,
                    amount = round2(itemAmount)
                )
            )
        }
        return grouped
    }

    private data class CleanedAccountResult(
        val records: List<TransactionRecord>,
        val rawRowCount: Int,
        val duplicatesRemoved: Int,
        val autoCategorizedCount: Int,
        val anomalies: List<BalanceAnomaly>,
        val detectedIpoHolds: List<IpoHoldRecord> = emptyList()
    )

    private fun cleanAndDeduplicateRows(
        rows: List<List<String>>,
        accountType: AccountType,
        abbreviations: List<AbbreviationRule>,
        splitsByUniqueId: Map<String, List<TransactionSplitItem>> = emptyMap(),
        excludeSignatureKeys: Set<String> = emptySet()
    ): CleanedAccountResult {
        if (rows.isEmpty()) {
            return CleanedAccountResult(emptyList(), 0, 0, 0, emptyList())
        }

        val startIndex = if (rows.first().firstOrNull()?.contains("Date", ignoreCase = true) == true) 1 else 0
        val dateOrder = inferDateOrder(rows.drop(startIndex).mapNotNull { it.getOrNull(0) })
        var rawValidCount = 0
        var duplicatesRemoved = 0
        var autoCategorizedCount = 0

        val seenKeys = LinkedHashMap<String, TransactionRecord>()
        val seenRawScores = HashMap<String, Int>()
        val isPrimaryOrSubBank = accountType == AccountType.DEBIT ||
            accountType == AccountType.SIDDHARTHA ||
            accountType == AccountType.MYRA_NABIL

        for (i in startIndex until rows.size) {
            val row = rows[i]
            if (row.size < 5) continue

            val rawDate = row[0].trim()
            val desc = row[1].trim()
            val debit = parseMoney(row[2])
            val credit = parseMoney(row[3])
            val balance = parseMoney(row[4])
            val sheetCat = if (row.size >= 6) row[5].trim() else ""
            val categoryOverride = if (isPrimaryOrSubBank && row.size >= 8) row[7].trim() else ""
            val sheetUniqueId = if (accountType == AccountType.DEBIT && row.size >= 7) {
                row[6].trim().uppercase(Locale.US)
            } else {
                ""
            }

            val hasDateOrOpening = rawDate.isNotEmpty() ||
                desc.contains("Opening Balance", ignoreCase = true) ||
                desc.contains("Balance Anchor", ignoreCase = true)
            if (!hasDateOrOpening && debit == 0.0 && credit == 0.0) continue

            val dateIso = if (rawDate.isEmpty()) "0000-00-00" else parseToIsoDate(rawDate, dateOrder == DateOrder.DAY_FIRST)
            if (excludeSignatureKeys.isNotEmpty() && dateIso != "0000-00-00") {
                val overlapSig = "$dateIso|${toCents(debit)}|${toCents(credit)}|${toCents(balance)}"
                if (overlapSig in excludeSignatureKeys) {
                    duplicatesRemoved++
                    continue
                }
            }

            rawValidCount++

            // Bank sync scripts frequently re-append raw bank descriptions after the user edits a row's
            // description/category in Google Sheets. On a single balance-reporting account, identical
            // (date, debit, credit, resulting running balance) identifies the exact same ledger event.
            val dedupKey = if ((accountType == AccountType.DEBIT || accountType == AccountType.MYRA_NABIL) && dateIso != "0000-00-00") {
                "${accountType.name}|$dateIso|${toCents(debit)}|${toCents(credit)}|${toCents(balance)}"
            } else {
                "${accountType.name}|$dateIso|${desc.lowercase(Locale.US)}|${toCents(debit)}|${toCents(credit)}|${toCents(balance)}"
            }

            val (baseRawDesc, descSplits) = extractSplitsFromDescription(desc)
            val sheetTabSplits = if (sheetUniqueId.isNotEmpty()) splitsByUniqueId[sheetUniqueId].orEmpty() else emptyList()
            val parsedSplits = sheetTabSplits.ifEmpty { descSplits }
            val normalizedDesc = normalizeDescription(baseRawDesc, abbreviations)
            val inferred = inferCategory(normalizedDesc, debit, credit)
            val (resolvedCategory, wasAutoCat) = when {
                categoryOverride.isNotBlank() -> categoryOverride to false
                // Honor explicit Google Sheets Column F Category verbatim when populated
                sheetCat.isNotBlank() && !sheetCat.equals("Uncategorized", ignoreCase = true) -> {
                    if (sheetCat.equals("Other", ignoreCase = true) && inferred != "Other" && inferred != "Uncategorized") {
                        inferred to true
                    } else {
                        sheetCat to false
                    }
                }
                parsedSplits.isNotEmpty() -> {
                    val dominant = parsedSplits.groupBy { it.category }.maxByOrNull { (_, items) -> items.sumOf { it.amount } }?.key
                    (dominant ?: inferred) to false
                }
                else -> inferred to true
            }
            val score = rowRichnessScore(desc, sheetCat) + if (parsedSplits.isNotEmpty()) 50 else 0

            val existing = seenKeys[dedupKey]
            if (existing != null) {
                duplicatesRemoved++
                val prevScore = seenRawScores[dedupKey] ?: 0
                if (score > prevScore) {
                    seenKeys[dedupKey] = existing.copy(
                        description = baseRawDesc,
                        normalizedDescription = normalizedDesc,
                        category = resolvedCategory,
                        autoCategorized = wasAutoCat,
                        splits = parsedSplits.ifEmpty { existing.splits }
                    )
                    seenRawScores[dedupKey] = score
                } else if ((existing.category.isBlank() || existing.category.equals("Uncategorized", ignoreCase = true) || existing.category.equals("Other", ignoreCase = true)) &&
                    sheetCat.isNotBlank() && !sheetCat.equals("Other", ignoreCase = true) && !sheetCat.equals("Uncategorized", ignoreCase = true)
                ) {
                    seenKeys[dedupKey] = existing.copy(
                        category = resolvedCategory,
                        autoCategorized = wasAutoCat,
                        splits = existing.splits.ifEmpty { parsedSplits }
                    )
                }
                continue
            }

            if (wasAutoCat) autoCategorizedCount++

            seenKeys[dedupKey] = TransactionRecord(
                id = "${accountType.name.lowercase(Locale.US)}_${seenKeys.size}_$dateIso",
                accountType = accountType,
                dateIso = dateIso,
                rawDate = rawDate,
                description = baseRawDesc,
                normalizedDescription = normalizedDesc,
                debit = debit,
                credit = credit,
                balance = balance,
                category = resolvedCategory,
                autoCategorized = wasAutoCat,
                splits = parsedSplits
            )
            seenRawScores[dedupKey] = score
        }

        // Preserve sheet order within identical dates, while ordering dates chronologically
        val indexed = seenKeys.values.toList().mapIndexed { idx, rec -> idx to rec }
        val sorted = indexed.sortedWith(compareBy<Pair<Int, TransactionRecord>> { it.second.dateIso }.thenBy { it.first })
            .map { it.second }

        // Running balance verification & C-ASBA IPO Hold auto-detection / allotment resolution
        val anomalies = mutableListOf<BalanceAnomaly>()
        val verified = mutableListOf<TransactionRecord>()
        val detectedHolds = mutableListOf<IpoHoldRecord>()
        var prevBal: Double? = null
        val checksRunningBalance = accountType == AccountType.DEBIT || accountType == AccountType.MYRA_NABIL
        val latestAccountDate = sorted.lastOrNull { it.dateIso.length == 10 && it.dateIso != "0000-00-00" }
            ?.let { runCatching { LocalDate.parse(it.dateIso, isoFormatter) }.getOrNull() }

        for (rec in sorted) {
            var isAnomaly = false
            var diff = 0.0
            if (prevBal != null && checksRunningBalance) {
                val expected = round2(prevBal - rec.debit + rec.credit)
                diff = round2(rec.balance - expected)
                if (abs(diff) > 0.05) {
                    // Case 1: C-ASBA IPO application hold (e.g., Rs. 5 fee + Rs. 1,000 blocked in Available Balance)
                    if (isIpoCasbaFee(rec) && diff <= -500.0) {
                        val holdAmt = round2(-diff)
                        val company = extractIpoCompanyName(rec)
                        detectedHolds += IpoHoldRecord(
                            id = "ipo_${accountType.name.lowercase(Locale.US)}_${rec.dateIso}_${toCents(holdAmt)}_${company.take(12).lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")}",
                            companyName = company,
                            appliedDateIso = rec.dateIso,
                            holdAmount = holdAmt,
                            feeAmount = rec.debit,
                            accountType = accountType,
                            sourceTxFingerprint = rec.fingerprintKey(),
                            status = "ACTIVE"
                        )
                        isAnomaly = false
                    } else if (isIpoCasbaAllotment(rec) && diff >= 500.0) {
                        // Case 2a: Official C-ASBA Allotment debit (Available Balance stays unchanged -> +holdAmount diff)
                        val allotCompany = extractIpoCompanyName(rec)
                        val matchingHoldIdx = findMatchingActiveIpoHoldIndex(
                            holds = detectedHolds,
                            amountHint = rec.debit,
                            diffAmount = diff,
                            companyHint = allotCompany
                        )
                        if (matchingHoldIdx >= 0) {
                            detectedHolds[matchingHoldIdx] = detectedHolds[matchingHoldIdx].copy(
                                holdAmount = round2(rec.debit),
                                status = "ALLOTTED",
                                resolvedDateIso = rec.dateIso
                            )
                        }
                        isAnomaly = false
                    } else {
                        // Case 2b: Subsequent Available Balance bounce-back releasing an earlier active IPO hold (Not Allotted)
                        val matchingHoldIdx = if (diff >= 500.0) {
                            findMatchingActiveIpoHoldIndex(
                                holds = detectedHolds,
                                amountHint = diff,
                                diffAmount = diff,
                                companyHint = ""
                            )
                        } else -1
                        if (matchingHoldIdx >= 0) {
                            detectedHolds[matchingHoldIdx] = detectedHolds[matchingHoldIdx].copy(
                                status = "RELEASED",
                                resolvedDateIso = rec.dateIso
                            )
                            isAnomaly = false
                        } else {
                            isAnomaly = true
                            anomalies += BalanceAnomaly(
                                dateIso = rec.dateIso,
                                description = rec.normalizedDescription.ifBlank { "(No description)" },
                                expectedBalance = expected,
                                actualBalance = rec.balance,
                                difference = diff
                            )
                        }
                    }
                }
            }
            if (checksRunningBalance || rec.balance != 0.0) {
                prevBal = rec.balance
            }
            verified += rec.copy(isBalanceAnomaly = isAnomaly, balanceDiff = diff)
        }

        // Prune stale unresolved auto-detected IPO holds older than 45 days (Nepal IPOs settle in ~10-25 days)
        val freshDetectedHolds = detectedHolds.filter { hold ->
            !hold.isActive || !isStaleAutoIpoHold(hold, latestAccountDate)
        }

        return CleanedAccountResult(
            records = verified,
            rawRowCount = rawValidCount,
            duplicatesRemoved = duplicatesRemoved,
            autoCategorizedCount = autoCategorizedCount,
            anomalies = anomalies,
            detectedIpoHolds = freshDetectedHolds
        )
    }

    private fun findMatchingActiveIpoHoldIndex(
        holds: List<IpoHoldRecord>,
        amountHint: Double,
        diffAmount: Double,
        companyHint: String
    ): Int {
        val cleanCompany = companyHint.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
        if (cleanCompany.length >= 5) {
            val byName = holds.indexOfLast { h ->
                if (!h.isActive) return@indexOfLast false
                val hName = h.companyName.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
                hName.length >= 5 && (hName.contains(cleanCompany.take(10)) || cleanCompany.contains(hName.take(10)))
            }
            if (byName >= 0) return byName
        }
        val exact = holds.indexOfLast { h ->
            h.isActive && (abs(diffAmount - h.holdAmount) <= 1.0 || abs(amountHint - h.holdAmount) <= 1.0)
        }
        if (exact >= 0) return exact
        return holds.indexOfLast { h ->
            h.isActive && diffAmount >= 1000.0 && h.holdAmount >= diffAmount && (h.holdAmount - diffAmount) <= 500.0
        }
    }

    internal fun isStaleAutoIpoHold(hold: IpoHoldRecord, referenceDate: LocalDate?): Boolean {
        if (!hold.isActive || referenceDate == null) return false
        val applied = runCatching { LocalDate.parse(hold.appliedDateIso, isoFormatter) }.getOrNull() ?: return false
        val ageDays = java.time.temporal.ChronoUnit.DAYS.between(applied, referenceDate)
        return ageDays > 45L
    }

    internal fun deduplicateDetectedIpoHolds(holds: List<IpoHoldRecord>): List<IpoHoldRecord> {
        if (holds.size <= 1) return holds
        val bySlot = LinkedHashMap<String, IpoHoldRecord>()
        holds.forEach { hold ->
            val normCompany = hold.companyName.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "").take(16)
            val key = "${hold.appliedDateIso}|$normCompany"
            val existing = bySlot[key]
            if (existing == null) {
                bySlot[key] = hold
            } else {
                val preferNew = (!hold.isActive && existing.isActive) ||
                    (hold.status == existing.status && hold.accountType == AccountType.MYRA_NABIL && existing.accountType == AccountType.DEBIT)
                if (preferNew) bySlot[key] = hold
            }
        }
        return bySlot.values.toList()
    }

    fun mergeDetectedIpoHolds(
        existingHolds: List<IpoHoldRecord>,
        detectedHolds: List<IpoHoldRecord>,
        referenceDate: LocalDate = LocalDate.now()
    ): List<IpoHoldRecord> {
        val byKey = LinkedHashMap<String, IpoHoldRecord>()
        existingHolds.forEach { h ->
            // Drop stale auto-detected ACTIVE holds >45d old; keep user-manual holds (blank fingerprint) & resolved holds
            val isAutoDetected = h.sourceTxFingerprint.isNotBlank()
            if (isAutoDetected && h.isActive && isStaleAutoIpoHold(h, referenceDate)) {
                return@forEach
            }
            val k = h.sourceTxFingerprint.ifBlank { h.id }
            byKey[k] = h
        }
        detectedHolds.forEach { fresh ->
            val k = fresh.sourceTxFingerprint.ifBlank { fresh.id }
            val existing = byKey[k]
            if (existing == null) {
                byKey[k] = fresh
            } else if (existing.isActive && (fresh.isAllotted || fresh.isReleased)) {
                byKey[k] = existing.copy(
                    holdAmount = if (fresh.isAllotted && fresh.holdAmount > 0.0) fresh.holdAmount else existing.holdAmount,
                    status = fresh.status,
                    resolvedDateIso = fresh.resolvedDateIso
                )
            }
        }
        return deduplicateDetectedIpoHolds(byKey.values.toList())
            .sortedByDescending { it.appliedDateIso }
    }

    /**
     * Reconciles cached IPO holds against already-synced SQLite transactions on startup/resume
     * (e.g., if a CASBA ALLOT row arrived earlier or an auto-detected hold aged past 45 days).
     */
    fun reconcileIpoHoldsWithTransactions(
        existingHolds: List<IpoHoldRecord>,
        transactions: List<TransactionRecord>,
        referenceDate: LocalDate = LocalDate.now()
    ): List<IpoHoldRecord> {
        if (existingHolds.isEmpty()) return emptyList()
        val allotRows = transactions.filter { isIpoCasbaAllotment(it) }
        val updated = existingHolds.mapNotNull { hold ->
            if (!hold.isActive) return@mapNotNull hold
            val matchedAllot = allotRows.lastOrNull { tx ->
                tx.dateIso >= hold.appliedDateIso &&
                    (tx.accountType == hold.accountType ||
                        extractIpoCompanyName(tx).lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "").take(10) ==
                        hold.companyName.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "").take(10))
            }
            if (matchedAllot != null) {
                hold.copy(
                    holdAmount = round2(matchedAllot.debit),
                    status = "ALLOTTED",
                    resolvedDateIso = matchedAllot.dateIso
                )
            } else if (hold.sourceTxFingerprint.isNotBlank() && isStaleAutoIpoHold(hold, referenceDate)) {
                null
            } else {
                hold
            }
        }
        return deduplicateDetectedIpoHolds(updated).sortedByDescending { it.appliedDateIso }
    }

    /**
     * Pairs matching bank-to-bank transfers across Nabil Salary (DEBIT), Siddhartha Bank (SIDDHARTHA),
     * and Myra (MYRA_NABIL) within +/-2 days, allowing up to Rs. 20 for ConnectIPS/Fonepay transfer fees
     * (e.g., Rs. 147,158 Nabil debit -> Rs. 147,150 Siddhartha credit with Rs. 8 cIPS charge).
     * Never mis-pairs C-ASBA IPO allotments, ATM withdrawals, salary credits, or everyday retail spends.
     */
    fun pairCrossBankSelfTransfers(txns: List<TransactionRecord>): List<TransactionRecord> {
        val bankAccounts = setOf(AccountType.DEBIT, AccountType.SIDDHARTHA, AccountType.MYRA_NABIL)
        val result = txns.toMutableList()
        val matchedCreditIndices = HashSet<Int>()

        fun parseDay(iso: String): LocalDate? =
            runCatching { LocalDate.parse(iso, isoFormatter) }.getOrNull()

        fun isExcludedFromCrossBankPairing(tx: TransactionRecord): Boolean {
            if (isIpoCasbaAllotment(tx) || isIpoCasbaFee(tx) || isAtmWithdrawal(tx)) return true
            val d = "${tx.normalizedDescription} ${tx.description}".lowercase(Locale.US)
            return d.contains("salary") || d.contains("payroll") || d.contains("ssf")
        }

        fun looksLikeBankTransfer(tx: TransactionRecord): Boolean {
            if (tx.category.equals("Transfers", ignoreCase = true) || tx.category.equals("Self Transfer", ignoreCase = true)) {
                return true
            }
            val d = "${tx.normalizedDescription} ${tx.description}".lowercase(Locale.US)
            return d.contains("accountft") || d.contains("ibft") || d.contains("cips") ||
                d.contains("fund trf") || d.contains("transfer") || d.contains("self") ||
                d.contains("siroj") || d.contains("nabil") || d.contains("siddhartha") ||
                d.contains("sbl") || d.contains("ips") || d.contains("fon:")
        }

        for (i in result.indices) {
            val debTx = result[i]
            if (debTx.accountType !in bankAccounts || debTx.debit <= 0.0 || debTx.credit > 0.0) continue
            if (isExcludedFromCrossBankPairing(debTx)) continue
            val debDate = parseDay(debTx.dateIso) ?: continue
            var bestMatchIdx = -1
            var bestFeeDiff = Double.MAX_VALUE
            for (j in result.indices) {
                if (i == j || j in matchedCreditIndices) continue
                val credTx = result[j]
                if (credTx.accountType !in bankAccounts || credTx.accountType == debTx.accountType) continue
                if (credTx.credit <= 0.0 || credTx.debit > 0.0) continue
                if (isExcludedFromCrossBankPairing(credTx)) continue
                if (!looksLikeBankTransfer(debTx) && !looksLikeBankTransfer(credTx)) continue
                val credDate = parseDay(credTx.dateIso) ?: continue
                val dayDelta = abs(java.time.temporal.ChronoUnit.DAYS.between(debDate, credDate))
                if (dayDelta > 2L) continue
                val feeDiff = round2(debTx.debit - credTx.credit)
                if (feeDiff in 0.0..20.0 && feeDiff < bestFeeDiff) {
                    bestFeeDiff = feeDiff
                    bestMatchIdx = j
                }
            }
            if (bestMatchIdx >= 0) {
                matchedCreditIndices += bestMatchIdx
                result[i] = debTx.copy(
                    category = "Self Transfer",
                    settledByTxId = debTx.settledByTxId.ifBlank { FLAG_CROSS_BANK_TRANSFER }
                )
                val credTx = result[bestMatchIdx]
                result[bestMatchIdx] = credTx.copy(
                    category = "Self Transfer",
                    settledByTxId = credTx.settledByTxId.ifBlank { FLAG_CROSS_BANK_TRANSFER }
                )
            }
        }
        return result
    }

    fun normalizeDescription(description: String, rules: List<AbbreviationRule>): String {
        val trimmed = description.trim()
        if (trimmed.isEmpty()) return ""
        val lower = trimmed.lowercase(Locale.US)
        for (rule in rules) {
            val abbr = rule.abbreviation.trim().lowercase(Locale.US)
            if (abbr.isNotEmpty() && (lower == abbr || lower.startsWith("$abbr ") || lower.startsWith("$abbr-"))) {
                val fixedFull = rule.fullWord.replace("Cigarrette", "Cigarette", ignoreCase = true)
                return if (lower == abbr) fixedFull else "$fixedFull (${trimmed})"
            }
        }
        return trimmed.replace("Cigarrette", "Cigarette", ignoreCase = true)
    }

    val SHEET_CATEGORIES = listOf(
        "Food & Dining",
        "Groceries",
        "Alcohol",
        "Cigarette",
        "Tobacco & Alcohol",
        "Personal & Lifestyle",
        "Healthcare",
        "Transportation",
        "Utilities & Subscriptions",
        "Home & Garden",
        "Financial & Investments",
        "Transfers",
        "Self Transfer",
        "Salary & Income",
        "Other"
    )

    const val FLAG_MOVED_TO_CASH_WALLET = "moved_to_cash_wallet"
    const val FLAG_SETTLED_SHOP_CREDIT = "settled_shop_credit"
    const val FLAG_CROSS_BANK_TRANSFER = "cross_bank_transfer"
    const val FLAG_CLIENT_PASS_THROUGH = "client_pass_through"

    fun isIpoCasbaFee(tx: TransactionRecord): Boolean {
        if (tx.debit <= 0.0 || tx.debit > 100.0) return false
        val desc = "${tx.normalizedDescription} ${tx.description}".lowercase(Locale.US)
        return (desc.contains("c-asba") || desc.contains("casba") || desc.contains("asba")) &&
            (desc.contains("ipo") || desc.contains("fee") || desc.contains("fpo"))
    }

    fun isIpoCasbaAllotment(tx: TransactionRecord): Boolean {
        if (tx.debit < 500.0) return false
        val desc = "${tx.normalizedDescription} ${tx.description}".lowercase(Locale.US)
        return (desc.contains("casba") || desc.contains("c-asba") || desc.contains("asba")) &&
            (desc.contains("allot") || desc.contains("ipo") || desc.contains("fpo"))
    }

    fun extractIpoCompanyName(tx: TransactionRecord): String {
        val raw = tx.description.ifBlank { tx.normalizedDescription }.trim()
        val afterIpo = raw.substringAfter("IPO", "").trimStart(' ', '-', ':', '/')
        val candidate = if (afterIpo.isNotBlank()) afterIpo else raw.substringAfter("Fee", raw).trimStart(' ', '-', ':', '/')
        return candidate.replace(Regex("\\s+"), " ").ifBlank { "IPO Application" }.take(44)
    }

    fun isNamasteOrPartyPayment(tx: TransactionRecord): Boolean {
        if (tx.debit <= 0.0) return false
        val desc = "${tx.normalizedDescription} ${tx.description}".lowercase(Locale.US)
        return desc.contains("namaste travel") || desc.contains("rezlive") || desc.contains("gaia")
    }

    fun isAtmWithdrawal(tx: TransactionRecord): Boolean {
        val isBank = tx.accountType == AccountType.DEBIT ||
            tx.accountType == AccountType.SIDDHARTHA ||
            tx.accountType == AccountType.MYRA_NABIL
        if (!isBank || tx.debit <= 0.0) return false
        val desc = "${tx.normalizedDescription} ${tx.description}".lowercase(Locale.US)
        return desc.contains("atm wdl") ||
            desc.contains("atm withdrawal") ||
            desc.contains("cash withdrawal") ||
            desc.contains("atm cash")
    }

    fun isSelfTransfer(tx: TransactionRecord): Boolean {
        if (tx.category.equals("Self Transfer", ignoreCase = true)) return true
        if (tx.category.equals("Client Pass-Through", ignoreCase = true)) return true
        if (tx.isClientPassThrough) return true
        if (tx.settledByTxId == FLAG_MOVED_TO_CASH_WALLET ||
            tx.settledByTxId == FLAG_SETTLED_SHOP_CREDIT ||
            tx.settledByTxId == FLAG_CROSS_BANK_TRANSFER ||
            tx.settledByTxId == FLAG_CLIENT_PASS_THROUGH
        ) {
            return true
        }
        val desc = "${tx.normalizedDescription} ${tx.description}".lowercase(Locale.US)
        return isSelfTransferDescription(desc)
    }

    fun isSelfTransferDescription(lowerDescription: String): Boolean =
        lowerDescription.contains("self transfer") ||
            lowerDescription.contains("own account") ||
            lowerDescription.contains("own bank") ||
            lowerDescription.contains("internal transfer") ||
            lowerDescription.contains("balance anchor") ||
            lowerDescription.contains("esewa load") ||
            lowerDescription.contains("load esewa") ||
            lowerDescription.contains("khalti load") ||
            lowerDescription.contains("load khalti") ||
            lowerDescription.contains("wallet load") ||
            lowerDescription.contains("imepay load") ||
            lowerDescription.contains("connectips self") ||
            lowerDescription.contains("/self/") ||
            lowerDescription.contains("-self ") ||
            lowerDescription.endsWith("-self") ||
            lowerDescription.contains("cips fund trf frm ips")

    /**
     * Identifies bank-to-bank or wallet transfers that move money without representing lifestyle
     * consumption, while keeping rent/bill/tuition transfers inside spending velocity.
     */
    fun isNonConsumptionTransfer(tx: TransactionRecord): Boolean {
        if (isSelfTransfer(tx)) return true
        if (isIpoCasbaAllotment(tx)) return true
        if (tx.category.equals("Transfers", ignoreCase = true)) {
            val desc = "${tx.normalizedDescription} ${tx.description}".lowercase(Locale.US)
            val looksLikeLivingExpense = desc.contains("rent") ||
                desc.contains("tuition") ||
                desc.contains("school") ||
                desc.contains("fee") ||
                desc.contains("bill") ||
                desc.contains("grocery") ||
                desc.contains("food") ||
                desc.contains("medical") ||
                desc.contains("hospital") ||
                desc.contains("house") ||
                desc.contains("salary")
            return !looksLikeLivingExpense
        }
        return false
    }

    fun inferCategory(description: String, debit: Double, credit: Double): String {
        val d = description.lowercase(Locale.US)
        val isLoanEntry = d.contains("gap loan") || d.contains("special loan") ||
            Regex("\\bloan\\b").containsMatchIn(d)
        if (credit > 0.0 && debit == 0.0) {
            return when {
                isLoanEntry -> "Financial & Investments"
                d.contains("salary") || d.contains("payroll") || d.contains("bonus") || d.contains("ssf") -> "Salary & Income"
                else -> "Transfers"
            }
        }
        return when {
            isLoanEntry -> "Financial & Investments"
            d.contains("salary") || d.contains("ssf") -> "Salary & Income"
            d.contains("cigar") || d.contains("churot") || d.contains("surya") || d.contains("shikhar") ||
                d.contains("rum") || d.contains("beer") || d.contains("wine") || d.contains("whisky") ||
                d.contains("whiskey") || d.contains("vodka") || d.contains("gin") || d.contains("soju") ||
                d.contains("raksi") || d.contains("tuborg") || d.contains("carlsberg") || d.contains("barahsinghe") ||
                d.contains("khukuri") || d.contains("mustang") || d.contains("ruslan") ||
                d.contains("old durbar") || d.contains("8848") || d.contains("gorkha strong") ||
                d.contains("tongba") || d.contains("chhyang") || d.contains("liquor") ||
                d.contains("alcohol") || d.contains("smoke") ||
                d == "cg" || d == "cig" || d == "ciggy" || d == "musta" || d == "pilot" -> "Tobacco & Alcohol"
            d.contains("c-asba") || d.contains("casba") || d.contains("nabil stock") || d.contains("dp-nabil") || d.contains("broker") ||
                d.contains("meroshare") || d.contains("dmat") || d.contains("demat") || d.contains("cdsc") ||
                d.contains("nepse") || d.contains("ipo") || d.contains("share") ||
                d.contains("cc pmt") || d.contains("card_payment") || d.contains("card payment") ||
                d.contains("atm wdl") || d.contains("atm withdrawal") || d.contains("gap loan") ||
                d.contains("virtualcard") || d.contains("renewmbanking") || d.contains("mobile banking") -> "Financial & Investments"
            isSelfTransferDescription(d) -> "Self Transfer"
            d.contains("ibft") || d.contains("accountft") || d.contains("cipsuserft") ||
                d.contains("transfer") || d.contains("tour spending") -> "Transfers"
            d.contains("trucare") || d.contains("usg") || d.contains("medical") || d.contains("medicine") ||
                d.contains("medicare") || d.contains("dental") || d.contains("thermometer") ||
                d.contains("enoxaparin") || d.contains("enoxparin") || d.contains("enax") ||
                d.contains("pharmacy") || d.contains("optical") || d.contains("drishti") ||
                d.contains("nespro") || d.contains("hospital") || d.contains("breastpad") ||
                d.contains("follow up") || d.contains("treatment") || Regex("\\bmed\\b").containsMatchIn(d) -> "Healthcare"
            d.contains("pathao") || d.contains("indrive") || d.contains("micro bus") || d.contains("taxi") ||
                d.contains("bus") || d.contains("petrol") || d.contains("fuel") || d.contains("travel") -> "Transportation"
            d.contains("recharge") || d.contains("voice + data") || d.contains("netflix") ||
                d.contains("google one") || d.contains("esecure") || d.contains("internet") ||
                d.contains("electricity") || d.contains("water") -> "Utilities & Subscriptions"
            d.contains("house expenses") || d.contains("monthly household") || d.contains("green organic grass") ||
                d.contains("cocopeat") || d.contains("vermicompost") || d.contains("gardening") ||
                d.contains("blower") || d.contains("mop") || d.contains("dustbin") ||
                d.contains("mosquito net") || d.contains("led bulb") || d.contains("fungicide") ||
                d.contains("table") -> "Home & Garden"
            d.contains("milk") || d.contains("dudh") || d.contains("egg") || d.contains("paneer") ||
                d.contains("fish") || d.contains("sausage") || d.contains("vegetable") ||
                d.contains("mustard") || d.contains("fruit") || d.contains("apple") || d.contains("kiwi") ||
                d.contains("strawberry") || d.contains("pomegranate") || d.contains("aamala") ||
                d.contains("curd") || d.contains("dahi") || d.contains("ghee") ||
                d.contains("coriander") || d.contains("corainder") || d.contains("tomato") || d.contains("tomoato") ||
                d.contains("chillies") || d.contains("khurs") || d.contains("kirana") -> "Groceries"
            d.contains("khaja") || d.contains("kha") || d.contains("chiya") || d.contains("tea") ||
                d.contains("coffee") || d.contains("breakfast") || d.contains("samosa") || d.contains("chowmein") ||
                d.contains("momo") || d.contains("burger") || d.contains("pizza") || d.contains("bakery") ||
                d.contains("cake") || d.contains("cak") || d.contains("sweets") || d.contains("laddu") ||
                d.contains("biscuit") || d.contains("lays") || d.contains("chips") || d.contains("choco") ||
                d.contains("ice cream") || d.contains("juice") || d.contains("frooti") || d.contains("coke") ||
                d.contains("katti roll") || d.contains("aloo chop") || d.contains("canteen") ||
                d.contains("refreshment") || d.contains("kitkat") -> "Food & Dining"
            d.contains("diamond") || d.contains("hair") || d.contains("shanti") || d.contains("beauty") ||
                d.contains("salon") || d.contains("holder") || d.contains("dhago") || d.contains("pant") ||
                d.contains("seed lens") || d.contains("sunglass") || d.contains("celebration") ||
                d.contains("baby shower") || d.contains("wipes") || d.contains("powder") ||
                d.contains("happydent") || d.contains("breas") || d.contains("socks") ||
                d.contains("gloves") || d.contains("slipper") -> "Personal & Lifestyle"
            else -> "Uncategorized"
        }
    }

    private fun parseSsf(rows: List<List<String>>): SsfSummary {
        val dataRow = rows.firstOrNull { row ->
            row.isNotEmpty() && parseMoney(row[0]) > 0.0
        } ?: return SsfSummary()

        val refundable = parseMoney(dataRow.getOrNull(0))
        val months = parseMoney(dataRow.getOrNull(1)).toInt()
        val pension = parseMoney(dataRow.getOrNull(2))
        val retirement = parseMoney(dataRow.getOrNull(3))
        val interest = parseMoney(dataRow.getOrNull(4))
        val accrued = parseMoney(dataRow.getOrNull(5))
        val loanPeriod = parseMoney(dataRow.getOrNull(6)).toInt()
        val duePrincipal = parseMoney(dataRow.getOrNull(7))
        val accountInterest = parseMoney(dataRow.getOrNull(8))
        val totalDue = parseMoney(dataRow.getOrNull(9)).let { if (it > 0.0) it else round2(duePrincipal + accountInterest) }
        val rawDiff = dataRow.getOrNull(10)?.trim() ?: ""
        val refErr = rawDiff.contains("#REF", ignoreCase = true) || rawDiff.contains("#ERROR", ignoreCase = true)
        val computedDiff = round2(refundable - totalDue)
        val interestSpread = parseMoney(dataRow.getOrNull(11)).let {
            if (it != 0.0) it else round2(accrued - accountInterest)
        }

        return SsfSummary(
            refundableAmount = refundable,
            contributedMonths = months,
            pensionAmount = pension,
            retirementAmount = retirement,
            interestAmount = interest,
            accruedInterest = accrued,
            loanAppliedPeriod = loanPeriod,
            duePrincipal = duePrincipal,
            accountInterest = accountInterest,
            totalDueAmount = totalDue,
            netEquity = computedDiff,
            netEquityWithAccrued = round2(refundable + accrued - totalDue),
            interestSpread = interestSpread,
            refErrorDetected = refErr
        )
    }

    private fun parseEarnings(rows: List<List<String>>): List<EarningEntry> {
        if (rows.isEmpty()) return emptyList()
        var currentMonth = ""
        val out = mutableListOf<EarningEntry>()
        for (row in rows) {
            val col0 = row.getOrNull(0)?.trim() ?: ""
            val col1 = row.getOrNull(1)?.trim() ?: ""
            val col2 = row.getOrNull(2)?.trim() ?: ""
            if (col0.equals("Month", ignoreCase = true) && col1.isNotEmpty()) {
                currentMonth = col1
                continue
            }
            val amt = parseMoney(col1)
            if (amt > 0.0 && col2.isNotEmpty() && !col2.equals("Sources", ignoreCase = true)) {
                out += EarningEntry(
                    monthLabel = currentMonth.ifBlank { "Recorded" },
                    source = col2,
                    amount = amt
                )
            }
        }
        return out
    }

    private fun parseAbbreviations(rows: List<List<String>>): List<AbbreviationRule> {
        val out = mutableListOf<AbbreviationRule>()
        for (row in rows) {
            if (row.size < 2) continue
            val k = row[0].trim()
            val v = row[1].trim()
            if (k.isEmpty() || k.equals("Abbreviation", ignoreCase = true)) continue
            out += AbbreviationRule(k, v)
        }
        return out
    }

    private fun extractRows(element: JsonElement?): List<List<String>> {
        val arr = element as? JsonArray ?: return emptyList()
        return arr.mapNotNull { rowEl ->
            val rowArr = rowEl as? JsonArray ?: return@mapNotNull null
            rowArr.map { cell ->
                when (cell) {
                    is JsonPrimitive -> cell.contentOrNull ?: ""
                    else -> cell.toString()
                }
            }
        }
    }

    private fun inferDateOrder(rawDates: List<String>): DateOrder? {
        var dayFirstVotes = 0
        var monthFirstVotes = 0
        rawDates.forEach { raw ->
            val clean = raw.trim()
            if (clean.length >= 10 && clean[4] == '-' && clean[7] == '-') return@forEach
            val separator = if ('/' in clean) '/' else if ('-' in clean) '-' else return@forEach
            val parts = clean.split(separator)
            if (parts.size < 3) return@forEach
            val first = parts[0].toIntOrNull() ?: return@forEach
            val second = parts[1].toIntOrNull() ?: return@forEach
            when {
                first > 12 && first <= 31 && second in 1..12 -> dayFirstVotes++
                second > 12 && second <= 31 && first in 1..12 -> monthFirstVotes++
            }
        }
        return when {
            dayFirstVotes > monthFirstVotes -> DateOrder.DAY_FIRST
            monthFirstVotes > dayFirstVotes -> DateOrder.MONTH_FIRST
            else -> null
        }
    }

    fun parseToIsoDate(raw: String, preferDayFirst: Boolean = false): String {
        val clean = raw.trim()
        if (clean.isEmpty()) return "0000-00-00"

        // Already ISO yyyy-MM-dd (or starts with ISO timestamp); validate the calendar date.
        if (clean.length >= 10 && clean[4] == '-' && clean[7] == '-') {
            return runCatching { LocalDate.parse(clean.substring(0, 10), isoFormatter).format(isoFormatter) }
                .getOrDefault("0000-00-00")
        }

        // Google Sheets numeric serial date (days since 1899-12-30)
        val serial = clean.toDoubleOrNull()
        if (serial != null && serial in 30000.0..70000.0) {
            return runCatching { LocalDate.of(1899, 12, 30).plusDays(serial.toLong()).format(isoFormatter) }
                .getOrDefault("0000-00-00")
        }

        // Parse slash or hyphen dates. Unambiguous values override the inferred column order;
        // unresolved ambiguous values default to US month-first.
        val sep = if (clean.contains('/')) '/' else if (clean.contains('-')) '-' else null
        if (sep != null) {
            val parts = clean.split(sep).map { it.trim() }
            if (parts.size >= 3) {
                val p0 = parts[0].toIntOrNull()
                val p1 = parts[1].toIntOrNull()
                val rawYear = parts[2].takeWhile { it.isDigit() }
                val year = when (rawYear.length) {
                    2 -> 2000 + (rawYear.toIntOrNull() ?: 0)
                    4 -> rawYear.toIntOrNull() ?: 0
                    else -> 0
                }
                if (p0 != null && p1 != null && year in 2000..2100) {
                    val dayFirst = when {
                        p0 > 12 -> true
                        p1 > 12 -> false
                        else -> preferDayFirst
                    }
                    val month = if (dayFirst) p1 else p0
                    val day = if (dayFirst) p0 else p1
                    return runCatching { LocalDate.of(year, month, day).format(isoFormatter) }
                        .getOrDefault("0000-00-00")
                }
            }
        }
        return "0000-00-00"
    }

    private fun parseCsvLine(line: String): List<String> {
        val result = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' && inQuotes && i + 1 < line.length && line[i + 1] == '"' -> {
                    sb.append('"')
                    i++
                }
                ch == '"' -> inQuotes = !inQuotes
                ch == ',' && !inQuotes -> {
                    result += sb.toString().trim()
                    sb.clear()
                }
                else -> sb.append(ch)
            }
            i++
        }
        result += sb.toString().trim()
        return result
    }

    fun parseMoney(raw: String?): Double {
        if (raw.isNullOrBlank()) return 0.0
        val cleaned = raw.trim()
            .replace(",", "")
            .replace("Rs.", "", ignoreCase = true)
            .replace("NPR", "", ignoreCase = true)
            .replace(" ", "")
        if (cleaned.startsWith("#")) return 0.0
        return cleaned.toDoubleOrNull() ?: 0.0
    }

    fun rowRichnessScore(description: String, sheetCategory: String): Int {
        var score = 0
        val cat = sheetCategory.trim()
        if (cat.isNotEmpty() && !cat.equals("Other", ignoreCase = true) && !cat.equals("Uncategorized", ignoreCase = true)) {
            score += 100
        } else if (cat.isNotEmpty()) {
            score += 20
        }
        val d = description.trim()
        if (d.isNotEmpty() && !d.all { it.isDigit() }) {
            score += 50
        }
        score += d.length.coerceAtMost(60)
        return score
    }

    private fun toCents(value: Double): Long = (value * 100.0).roundToLong()

    fun round2(value: Double): Double = (value * 100.0).roundToLong() / 100.0

    fun defaultAbbreviations(): List<AbbreviationRule> = listOf(
        AbbreviationRule("cg", "Cigarette"),
        AbbreviationRule("cig", "Cigarette"),
        AbbreviationRule("Pilot", "Cigarette"),
        AbbreviationRule("ciggy", "Cigarette"),
        AbbreviationRule("ATM WDL", "Monthly Household Expenses")
    )
}
