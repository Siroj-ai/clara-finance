package com.personalsecretary.app.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.personalsecretary.app.BuildConfig
import com.personalsecretary.app.ai.AdvisorActionDelegate
import com.personalsecretary.app.ai.AdvisorToolBox
import com.personalsecretary.app.ai.AdvisorTurnHistoryItem
import com.personalsecretary.app.ai.GeminiCloudAdvisorClient
import com.personalsecretary.app.ai.GemmaAdvisorEngine
import com.personalsecretary.app.ai.GemmaEngineState
import com.personalsecretary.app.ai.OpenAiCompatibleAdvisorClient
import com.personalsecretary.app.ai.PendingAdvisorAction
import com.personalsecretary.app.ai.ResolvedAdvisorBrain
import com.personalsecretary.app.ai.activeAdvisorStatusLabel
import com.personalsecretary.app.ai.resolveAdvisorBrain
import com.personalsecretary.app.data.AccountType
import com.personalsecretary.app.data.CashFlowForecastEngine
import com.personalsecretary.app.data.ChatMessage
import com.personalsecretary.app.data.ChatRole
import com.personalsecretary.app.data.ClientDealRecord
import com.personalsecretary.app.data.DayBookParserAndHygiene
import com.personalsecretary.app.data.DayBookSyncClient
import com.personalsecretary.app.data.EarningEntry
import com.personalsecretary.app.data.ExecutiveAnalyticsEngine
import com.personalsecretary.app.data.ExecutiveSnapshot
import com.personalsecretary.app.data.FinancialHygieneReport
import com.personalsecretary.app.data.GeminiForecastReport
import com.personalsecretary.app.data.IpoHoldRecord
import com.personalsecretary.app.data.LedgerQueryEngine
import com.personalsecretary.app.data.SecretaryDatabase
import com.personalsecretary.app.data.SecretaryProfile
import com.personalsecretary.app.data.SsfLoanPayoffPlanner
import com.personalsecretary.app.data.SsfSummary
import com.personalsecretary.app.data.TransactionRecord
import com.personalsecretary.app.data.TransactionSplitItem
import com.personalsecretary.app.data.displayLabel
import com.personalsecretary.app.data.sheetTabNameOrNull
import com.personalsecretary.app.media.SecretaryMediaStore
import com.personalsecretary.app.update.OtaUpdateManager
import com.personalsecretary.app.update.OtaUpdateState
import com.personalsecretary.app.update.withAvailableRelease
import com.personalsecretary.app.update.withDownloadFinished
import com.personalsecretary.app.update.updateAndGetResult
import com.personalsecretary.app.work.DailyBriefingWorker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale
import java.util.UUID

data class SecretaryUiState(
    val profile: SecretaryProfile = SecretaryProfile(),
    val snapshot: ExecutiveSnapshot = ExecutiveSnapshot(),
    val transactions: List<TransactionRecord> = emptyList(),
    val chatMessages: List<ChatMessage> = emptyList(),
    val pendingAdvisorActions: List<PendingAdvisorAction> = emptyList(),
    val executingAdvisorActionIds: Set<String> = emptySet(),
    val streamingReply: String = "",
    val isGeneratingChat: Boolean = false,
    val isThinkingChat: Boolean = false,
    val advisorThinkingStatus: String? = null,
    val isTestingGeminiKey: Boolean = false,
    val isTestingOpenAiKey: Boolean = false,
    val briefingText: String = "",
    val isGeneratingBriefing: Boolean = false,
    val forecastReport: GeminiForecastReport? = null,
    val isGeneratingForecast: Boolean = false,
    val forecastError: String? = null,
    val isSyncingFinances: Boolean = false,
    val syncStatusMessage: String? = null,
    val engineState: GemmaEngineState = GemmaEngineState(),
    val detectedModels: List<File> = emptyList(),
    val modelImportProgress: String? = null,
    val otaState: OtaUpdateState = OtaUpdateState(),
    val statusToast: String? = null
) {
    val activeAdvisorStatusLabel: String
        get() = activeAdvisorStatusLabel(profile, engineState)

    val isAdvisorAiReady: Boolean
        get() = resolveAdvisorBrain(profile, engineState.isReady) != ResolvedAdvisorBrain.DETERMINISTIC

    val hasGeminiKey: Boolean
        get() = profile.geminiApiKey.trim().isNotEmpty()

    val effectiveForecastReport: GeminiForecastReport?
        get() {
            val cached = forecastReport
            if (cached != null && cached.headline.isNotBlank()) return cached
            val fc = snapshot.forecast ?: return null
            return CashFlowForecastEngine.buildDeterministicFallbackReport(fc, profile)
        }

    val isForecastStale: Boolean
        get() {
            val sig = snapshot.forecast?.dataSignature ?: return false
            val cached = forecastReport ?: return hasGeminiKey
            return cached.isAiGenerated && cached.dataSignature != sig
        }
}

class SecretaryViewModel(application: Application) : AndroidViewModel(application) {

    private val database = SecretaryDatabase(application)
    private val actionResultJson = Json { ignoreUnknownKeys = true }
    private val advisorActionMutex = Mutex()
    private val syncClient = DayBookSyncClient()
    private val mediaStore = SecretaryMediaStore(application)
    val otaManager = OtaUpdateManager(application)
    private val gemmaEngine = GemmaAdvisorEngine(application)
    private val geminiCloudAdvisor = GeminiCloudAdvisorClient()
    private val openAiCloudAdvisor = OpenAiCompatibleAdvisorClient()

    private val _uiState = MutableStateFlow(SecretaryUiState())
    val uiState: StateFlow<SecretaryUiState> = _uiState.asStateFlow()

    private var ssfCache = SsfSummary()
    private var earningsCache = emptyList<EarningEntry>()
    private var hygieneCache = FinancialHygieneReport()
    private var ipoHoldsCache = emptyList<IpoHoldRecord>()
    private var clientDealsCache = emptyList<ClientDealRecord>()
    private var lastDayBookSyncMillis: Long = 0L

    private var generationJob: Job? = null

    init {
        observeEngine()
        loadInitialState()
    }

    private fun observeEngine() {
        viewModelScope.launch {
            gemmaEngine.state.collect { st ->
                _uiState.update { it.copy(engineState = st) }
            }
        }
        // Auto-clear transient status banner after 4s so it doesn't stay stuck across tabs
        viewModelScope.launch {
            _uiState
                .map { it.statusToast }
                .distinctUntilChanged()
                .collectLatest { toast ->
                    if (!toast.isNullOrBlank()) {
                        delay(4000L)
                        _uiState.update { cur ->
                            if (cur.statusToast == toast) cur.copy(statusToast = null) else cur
                        }
                    }
                }
        }
    }

    private fun loadInitialState() {
        viewModelScope.launch {
            val profile = database.loadProfile()
            val profileStorageWarning = database.consumeProfileStorageWarning()
            database.reclassifyUncategorizedTransactions()
            val txns = database.loadTransactions()
            ssfCache = database.loadSsfSummary()
            earningsCache = database.loadEarnings()
            hygieneCache = database.loadHygieneReport()
            val loadedHolds = database.loadIpoHolds()
            val reconciledHolds = DayBookParserAndHygiene.reconcileIpoHoldsWithTransactions(loadedHolds, txns)
            if (reconciledHolds != loadedHolds) {
                database.saveIpoHolds(reconciledHolds)
            }
            ipoHoldsCache = reconciledHolds
            clientDealsCache = database.loadClientDeals()
            lastDayBookSyncMillis = database.loadLastDayBookSyncMillis()
            val chat = database.loadChatMessages(80)
            val briefing = database.loadLatestBriefing()
            val cachedForecast = database.loadForecastReport()
            val detected = withContext(Dispatchers.IO) { mediaStore.scanKnownModelPaths() }

            // Auto-fill model path if not set yet and gemma-4-E4B-it.litertlm is already on device
            val resolvedProfile = if (profile.modelPath.isBlank() && detected.isNotEmpty()) {
                val preferred = detected.firstOrNull { it.name.contains("gemma-4", ignoreCase = true) } ?: detected.first()
                profile.copy(modelPath = preferred.absolutePath)
            } else {
                profile
            }
            if (resolvedProfile != profile) {
                database.saveProfile(resolvedProfile)
            }

            _uiState.update {
                it.copy(
                    profile = resolvedProfile,
                    transactions = txns,
                    chatMessages = chat,
                    briefingText = briefing,
                    forecastReport = cachedForecast,
                    detectedModels = detected,
                    statusToast = profileStorageWarning
                )
            }
            recomputeSnapshot()
            maybeRefreshGeminiForecastSilent()
            if (resolvedProfile.autoLoadModelOnStart && resolvedProfile.modelPath.isNotBlank() && File(resolvedProfile.modelPath).exists()) {
                loadGemmaModel()
            }
            if (!BuildConfig.DEBUG && resolvedProfile.autoCheckUpdates && resolvedProfile.githubRepo.contains("/")) {
                checkForOtaUpdate(silent = true)
            }
            maybeAutoSyncDayBook(minIntervalMs = 5L * 60L * 1000L)
        }
    }

    private fun recomputeSnapshot() {
        val current = _uiState.value
        val snap = ExecutiveAnalyticsEngine.computeSnapshot(
            transactions = current.transactions,
            ssf = ssfCache,
            earnings = earningsCache,
            hygiene = hygieneCache,
            profile = current.profile,
            ipoHolds = ipoHoldsCache,
            clientDeals = clientDealsCache
        )
        _uiState.update { it.copy(snapshot = snap) }
    }

    private fun mergeDetectedIpoHolds(detected: List<IpoHoldRecord>): List<IpoHoldRecord> {
        return DayBookParserAndHygiene.mergeDetectedIpoHolds(
            existingHolds = ipoHoldsCache,
            detectedHolds = detected
        )
    }

    fun onForegroundResume() {
        viewModelScope.launch {
            val dbSyncTs = database.loadLastDayBookSyncMillis()
            if (dbSyncTs > lastDayBookSyncMillis) {
                lastDayBookSyncMillis = dbSyncTs
                val txns = database.loadTransactions()
                ssfCache = database.loadSsfSummary()
                earningsCache = database.loadEarnings()
                hygieneCache = database.loadHygieneReport()
                val loadedHolds = database.loadIpoHolds()
                val reconciledHolds = DayBookParserAndHygiene.reconcileIpoHoldsWithTransactions(loadedHolds, txns)
                if (reconciledHolds != loadedHolds) {
                    database.saveIpoHolds(reconciledHolds)
                }
                ipoHoldsCache = reconciledHolds
                _uiState.update { it.copy(transactions = txns) }
                recomputeSnapshot()
            }
            maybeAutoSyncDayBook(minIntervalMs = 10L * 60L * 1000L)
        }
    }

    fun onMemoryPressure() {
        viewModelScope.launch {
            if (_uiState.value.engineState.isReady && !_uiState.value.isGeneratingChat) {
                gemmaEngine.unload()
            }
        }
    }

    fun syncAllSources() {
        syncDayBook()
    }

    fun updateTransactionDetails(
        txId: String,
        newDescription: String,
        newCategory: String,
        splits: List<TransactionSplitItem> = emptyList()
    ) {
        viewModelScope.launch {
            val existing = _uiState.value.transactions.firstOrNull { it.id == txId }
            val cleanDesc = DayBookParserAndHygiene.stripSplitTag(
                newDescription.trim().ifBlank { existing?.normalizedDescription.orEmpty() }
            )
            val validSplits = splits.filter { it.amount > 0.0 }
            val dominantSplitCat = validSplits
                .groupBy { it.category.ifBlank { "Other" } }
                .maxByOrNull { (_, list) -> list.sumOf { it.amount } }
                ?.key
            val cleanCat = when {
                validSplits.isNotEmpty() && existing?.accountType == AccountType.DEBIT -> "Split"
                newCategory.trim().isNotBlank() &&
                    !newCategory.equals("Uncategorized", ignoreCase = true) -> newCategory.trim()
                dominantSplitCat != null -> dominantSplitCat
                else -> "Uncategorized"
            }

            database.updateTransactionDetails(
                txId = txId,
                newDescription = cleanDesc,
                newCategory = cleanCat,
                splits = validSplits,
                txFingerprint = existing?.fingerprintKey()
            )
            val updated = database.loadTransactions()
            val scriptUrl = _uiState.value.profile.appsScriptUrl
            val remoteSheetName = existing?.accountType?.sheetTabNameOrNull()
            val shouldSyncRemote = remoteSheetName != null && scriptUrl.startsWith("https://")
            val splitSuffix = if (validSplits.isNotEmpty()) " (${validSplits.size} split items)" else ""
            _uiState.update {
                it.copy(
                    transactions = updated,
                    statusToast = if (shouldSyncRemote) {
                        "Saved '$cleanCat'$splitSuffix locally — syncing to Google Sheets..."
                    } else {
                        "Updated entry as '$cleanCat'$splitSuffix."
                    }
                )
            }
            recomputeSnapshot()

            if (existing != null && remoteSheetName != null && shouldSyncRemote) {
                val isDebitSheet = existing.accountType == AccountType.DEBIT
                val remoteDesc = if (isDebitSheet) {
                    cleanDesc
                } else {
                    DayBookParserAndHygiene.encodeSplitDescription(cleanDesc, validSplits)
                }
                val res = syncClient.postTransactionUpdateToAppsScript(
                    rawUrl = scriptUrl,
                    sheetName = remoteSheetName,
                    dateIso = existing.dateIso,
                    debit = existing.debit,
                    credit = existing.credit,
                    balance = existing.balance,
                    newDescription = remoteDesc,
                    newCategory = if (isDebitSheet && validSplits.isNotEmpty()) "" else cleanCat,
                    splits = if (isDebitSheet) validSplits else emptyList(),
                    syncSplits = isDebitSheet
                )
                res.onSuccess { msg ->
                    _uiState.update { it.copy(statusToast = "$msg ('$cleanCat'$splitSuffix).") }
                }.onFailure { err ->
                    _uiState.update {
                        it.copy(statusToast = "Saved locally; Sheet sync note: ${err.localizedMessage}")
                    }
                }
            }
        }
    }

    fun triggerSmartAlertsNow() {
        DailyBriefingWorker.runNow(getApplication())
        _uiState.update {
            it.copy(statusToast = "Running spending & budget clarity alert check...")
        }
    }

    fun maybeAutoSyncDayBook(minIntervalMs: Long = 10L * 60L * 1000L) {
        val profile = _uiState.value.profile
        if (!profile.autoSyncDayBook) return
        val hasRemote = profile.appsScriptUrl.startsWith("https://") || profile.spreadsheetId.isNotBlank()
        if (!hasRemote) return
        if (_uiState.value.isSyncingFinances) return
        val elapsed = System.currentTimeMillis() - lastDayBookSyncMillis
        if (elapsed < minIntervalMs) return
        syncDayBook(silent = true)
    }

    fun syncDayBook(silent: Boolean = false) {
        if (_uiState.value.isSyncingFinances) return
        val profile = _uiState.value.profile
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSyncingFinances = true,
                    syncStatusMessage = if (silent) it.syncStatusMessage else "Syncing Day Book..."
                )
            }
            val result = when {
                profile.appsScriptUrl.startsWith("https://") ->
                    syncClient.syncFromAppsScript(profile.appsScriptUrl)
                profile.spreadsheetId.isNotBlank() ->
                    syncClient.syncFromPublicSheetCsv(profile.spreadsheetId)
                else -> Result.failure(IllegalStateException("Configure your Apps Script URL or import a CSV/TSV in Studio."))
            }

            result.onSuccess { bundle ->
                database.saveFinancialBundle(
                    transactions = bundle.transactions,
                    ssf = bundle.ssfSummary,
                    earnings = bundle.earnings,
                    abbreviations = bundle.abbreviations,
                    hygiene = bundle.hygieneReport,
                    hasSplitItemsTab = bundle.hasSplitItemsTab
                )
                val mergedTransactions = database.loadTransactions()
                lastDayBookSyncMillis = System.currentTimeMillis()
                ssfCache = bundle.ssfSummary
                earningsCache = bundle.earnings
                hygieneCache = bundle.hygieneReport
                val mergedHolds = mergeDetectedIpoHolds(bundle.detectedIpoHolds)
                if (mergedHolds != ipoHoldsCache) {
                    ipoHoldsCache = mergedHolds
                    database.saveIpoHolds(mergedHolds)
                }
                val label = if (silent) "Auto-synced" else "Synced"
                _uiState.update {
                    it.copy(
                        transactions = mergedTransactions,
                        isSyncingFinances = false,
                        syncStatusMessage = "$label ${bundle.hygieneReport.uniqueDebitRows} unique rows (${bundle.hygieneReport.duplicatesRemoved} duplicates filtered).",
                        statusToast = if (silent) it.statusToast else "Day Book synced cleanly."
                    )
                }
                recomputeSnapshot()
                maybeRefreshGeminiForecastSilent()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isSyncingFinances = false,
                        syncStatusMessage = if (silent) it.syncStatusMessage else (err.localizedMessage ?: "Day Book sync failed.")
                    )
                }
            }
        }
    }

    fun importCsvOrTsvFile(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncingFinances = true, statusToast = "Importing spreadsheet file...") }
            try {
                loadOnIoThenApply(
                    load = {
                        val text = getApplication<Application>().contentResolver.openInputStream(uri)
                            ?.bufferedReader()?.use { it.readText() }
                            ?: throw IllegalStateException("Unable to read selected file.")
                        val ts = SimpleDateFormat("MMM d, hh:mm a", Locale.getDefault()).format(Date())
                        val cleanText = DayBookParserAndHygiene.stripBomAndWhitespace(text)
                        val bundle = if (DayBookParserAndHygiene.looksLikeJson(cleanText)) {
                            DayBookParserAndHygiene.parseAppsScriptBootstrapJson(cleanText, "Imported JSON ($ts)")
                        } else {
                            DayBookParserAndHygiene.parseCsvOrTsvDebitSheet(cleanText, "Imported CSV/TSV ($ts)")
                        }
                        database.saveFinancialBundle(
                            transactions = bundle.transactions,
                            ssf = bundle.ssfSummary,
                            earnings = bundle.earnings,
                            abbreviations = bundle.abbreviations,
                            hygiene = bundle.hygieneReport,
                            hasSplitItemsTab = bundle.hasSplitItemsTab
                        )
                        bundle to database.loadTransactions()
                    },
                    applyOnCaller = { (bundle, mergedTransactions) ->
                        // viewModelScope.launch uses Main; cache/state/snapshot updates stay serialized there.
                        ssfCache = bundle.ssfSummary
                        earningsCache = bundle.earnings
                        hygieneCache = bundle.hygieneReport
                        _uiState.update {
                            it.copy(
                                transactions = mergedTransactions,
                                isSyncingFinances = false,
                                syncStatusMessage = "Imported ${bundle.hygieneReport.uniqueDebitRows} unique rows (${bundle.hygieneReport.duplicatesRemoved} duplicates removed).",
                                statusToast = "Spreadsheet imported successfully."
                            )
                        }
                        recomputeSnapshot()
                        maybeRefreshGeminiForecastSilent()
                    }
                )
            } catch (cancelled: CancellationException) {
                _uiState.update { it.copy(isSyncingFinances = false) }
                throw cancelled
            } catch (err: Throwable) {
                _uiState.update {
                    it.copy(
                        isSyncingFinances = false,
                        statusToast = "Import failed: ${err.localizedMessage}"
                    )
                }
            }
        }
    }

    fun addManualTransaction(
        description: String,
        amount: Double,
        isDebit: Boolean,
        category: String,
        pushRemote: Boolean,
        splits: List<TransactionSplitItem> = emptyList(),
        accountType: AccountType = AccountType.DEBIT,
        fundingSource: String = ""
    ) {
        viewModelScope.launch {
            val today = LocalDate.now()
            val iso = today.format(DateTimeFormatter.ISO_LOCAL_DATE)
            val sheetDate = "${today.monthValue}/${today.dayOfMonth}/${today.year}"
            val effectiveIsDebit = if (accountType == AccountType.WIFE_CASH || accountType == AccountType.SHOP_CREDIT) true else isDebit
            val cleanFundingSource = when (accountType) {
                AccountType.WIFE_CASH -> fundingSource.trim().ifBlank { "Cash (Wife)" }
                AccountType.OTHER_BANK -> fundingSource.trim().ifBlank { "Other Bank" }
                AccountType.CASH_WALLET -> fundingSource.trim().ifBlank { "Cash Wallet" }
                AccountType.SHOP_CREDIT -> fundingSource.trim().ifBlank { "Shop Credit" }
                else -> ""
            }
            val scriptUrl = _uiState.value.profile.appsScriptUrl
            val targetSheetTab = accountType.sheetTabNameOrNull()
            val supportsRemotePush = accountType == AccountType.DEBIT ||
                accountType == AccountType.SIDDHARTHA ||
                accountType == AccountType.MYRA_NABIL
            val shouldAttemptRemote = supportsRemotePush && targetSheetTab != null && pushRemote && scriptUrl.startsWith("https://")
            val remoteRefresh = if (shouldAttemptRemote) syncClient.syncFromAppsScript(scriptUrl) else null
            val refreshedSheetBalance = remoteRefresh?.getOrNull()?.transactions
                ?.lastOrNull { it.accountType == accountType && (accountType != AccountType.SIDDHARTHA || it.balance != 0.0) }
                ?.balance
                ?.takeIf { it.isFinite() }
                ?: if (remoteRefresh?.isSuccess == true) 0.0 else null
            val remotePreflight = if (supportsRemotePush) {
                DayBookSyncClient.manualWritePreflight(
                    pushRemote = pushRemote,
                    rawUrl = scriptUrl,
                    refreshSucceeded = remoteRefresh?.isSuccess == true
                )
            } else null

            val nextBal = when (accountType) {
                AccountType.WIFE_CASH -> 0.0
                AccountType.CASH_WALLET -> {
                    val prevCash = _uiState.value.snapshot.cashWalletBalance
                    DayBookSyncClient.computeNextBalance(prevCash, amount, effectiveIsDebit)
                }
                AccountType.SHOP_CREDIT -> {
                    val prevShopDue = _uiState.value.snapshot.unpaidShopCreditByShop[cleanFundingSource] ?: 0.0
                    DayBookParserAndHygiene.round2(prevShopDue + amount)
                }
                AccountType.OTHER_BANK -> {
                    val prevOther = _uiState.value.transactions
                        .lastOrNull {
                            it.accountType == AccountType.OTHER_BANK &&
                                it.fundingSource.equals(cleanFundingSource, ignoreCase = true)
                        }?.balance ?: 0.0
                    DayBookSyncClient.computeNextBalance(prevOther, amount, effectiveIsDebit)
                }
                AccountType.SIDDHARTHA -> {
                    val currentBal = DayBookSyncClient.resolveStartingBalance(
                        refreshedSheetBalance,
                        _uiState.value.snapshot.siddharthaBalance
                    )
                    DayBookSyncClient.computeNextBalance(currentBal, amount, effectiveIsDebit)
                }
                AccountType.MYRA_NABIL -> {
                    val currentBal = DayBookSyncClient.resolveStartingBalance(
                        refreshedSheetBalance,
                        _uiState.value.snapshot.myraNabilBalance
                    )
                    DayBookSyncClient.computeNextBalance(currentBal, amount, effectiveIsDebit)
                }
                else -> {
                    val currentBal = DayBookSyncClient.resolveStartingBalance(
                        refreshedSheetBalance,
                        _uiState.value.snapshot.debitBalance
                    )
                    DayBookSyncClient.computeNextBalance(currentBal, amount, effectiveIsDebit)
                }
            }
            val txId = "local_${UUID.randomUUID().toString().take(8)}"

            val cleanBaseDesc = DayBookParserAndHygiene.stripSplitTag(description)
            val validSplits = if (effectiveIsDebit) splits.filter { it.amount > 0.0 } else emptyList()
            val abbrev = database.loadAbbreviations().ifEmpty { DayBookParserAndHygiene.defaultAbbreviations() }
            val normalized = DayBookParserAndHygiene.normalizeDescription(cleanBaseDesc, abbrev)
            val dominantSplitCat = validSplits
                .groupBy { it.category.ifBlank { "Other" } }
                .maxByOrNull { (_, list) -> list.sumOf { it.amount } }
                ?.key
            val resolvedCat = when {
                validSplits.isNotEmpty() -> "Split"
                category.isNotBlank() -> category
                else -> dominantSplitCat ?: DayBookParserAndHygiene.inferCategory(
                    normalized,
                    if (effectiveIsDebit) amount else 0.0,
                    if (!effectiveIsDebit) amount else 0.0
                )
            }

            val record = TransactionRecord(
                id = txId,
                accountType = accountType,
                dateIso = iso,
                rawDate = sheetDate,
                description = cleanBaseDesc,
                normalizedDescription = normalized,
                debit = if (effectiveIsDebit) amount else 0.0,
                credit = if (!effectiveIsDebit) amount else 0.0,
                balance = nextBal,
                category = resolvedCat,
                splits = validSplits,
                fundingSource = cleanFundingSource
            )
            database.appendSingleTransaction(record)
            val updated = database.loadTransactions()
            hygieneCache = hygieneCache.copy(uniqueDebitRows = updated.count { it.accountType == AccountType.DEBIT })
            val splitMsg = if (validSplits.isNotEmpty()) " (${validSplits.size} split items)" else ""
            val initialToast = when (accountType) {
                AccountType.WIFE_CASH -> "Logged under Cash (Wife)$splitMsg — counted in habits & categories without touching bank balance."
                AccountType.CASH_WALLET -> "Logged under Cash Wallet$splitMsg — Cash in pocket updated."
                AccountType.SHOP_CREDIT -> "Added to $cleanFundingSource Khata$splitMsg — tracked in unpaid shop dues & spending."
                AccountType.OTHER_BANK -> "Logged under $cleanFundingSource$splitMsg (kept separate from Debit Card)."
                else -> remotePreflight?.localOnlyMessage ?: "Transaction$splitMsg saved locally."
            }
            _uiState.update { it.copy(transactions = updated, statusToast = initialToast) }
            recomputeSnapshot()

            if (shouldAttemptRemote && targetSheetTab != null && remotePreflight?.shouldPushRemote == true && remoteRefresh?.isSuccess == true) {
                val res = syncClient.postTransactionToAppsScript(
                    rawUrl = scriptUrl,
                    sheetName = targetSheetTab,
                    dateDisplay = sheetDate,
                    description = cleanBaseDesc,
                    amount = amount,
                    isDebit = effectiveIsDebit,
                    newBalance = nextBal,
                    category = if (validSplits.isNotEmpty()) "" else resolvedCat,
                    requestId = txId,
                    splits = validSplits
                )
                res.onSuccess { receipt ->
                    val actualBalance = receipt.balance ?: nextBal
                    if (actualBalance.isFinite() && kotlin.math.abs(actualBalance - nextBal) >= 0.005) {
                        database.updateTransactionBalance(txId, actualBalance)
                        val refreshedTransactions = database.loadTransactions()
                        _uiState.update { it.copy(transactions = refreshedTransactions) }
                        recomputeSnapshot()
                    }
                    _uiState.update { it.copy(statusToast = "Saved locally and pushed to Day Book$splitMsg.") }
                }.onFailure { err ->
                    _uiState.update {
                        it.copy(statusToast = "Saved locally only; Day Book write failed: ${err.localizedMessage ?: "unknown error"}")
                    }
                }
            }
        }
    }

    /**
     * 1-tap ATM Withdrawal -> Cash Wallet conversion:
     * Marks the Debit Card ATM row as Self Transfer (preventing a one-day lump expense spike)
     * and credits the exact withdrawal amount into local Cash Wallet so daily cash spends track accurately.
     */
    fun moveAtmWithdrawalToCashWallet(txId: String) {
        viewModelScope.launch {
            val existing = _uiState.value.transactions.firstOrNull { it.id == txId } ?: return@launch
            val isBank = existing.accountType == AccountType.DEBIT ||
                existing.accountType == AccountType.SIDDHARTHA ||
                existing.accountType == AccountType.MYRA_NABIL
            if (!isBank || existing.debit <= 0.0) return@launch
            if (existing.settledByTxId == DayBookParserAndHygiene.FLAG_MOVED_TO_CASH_WALLET) {
                _uiState.update { it.copy(statusToast = "This ATM withdrawal is already in your Cash Wallet.") }
                return@launch
            }
            val amount = existing.debit
            val newDesc = existing.normalizedDescription.ifBlank { existing.description }.ifBlank { "ATM Cash Withdrawal" }
            database.updateTransactionDetails(
                txId = existing.id,
                newDescription = newDesc,
                newCategory = "Self Transfer",
                splits = emptyList(),
                txFingerprint = existing.fingerprintKey()
            )
            database.markTransactionsSettled(
                txIds = listOf(existing.id),
                settledByTxId = DayBookParserAndHygiene.FLAG_MOVED_TO_CASH_WALLET
            )
            val newCashBalance = DayBookParserAndHygiene.round2(_uiState.value.snapshot.cashWalletBalance + amount)
            val cashLoadRecord = TransactionRecord(
                id = "cashload_${UUID.randomUUID().toString().take(8)}",
                accountType = AccountType.CASH_WALLET,
                dateIso = existing.dateIso,
                rawDate = existing.rawDate,
                description = "ATM Cash Load (${existing.dateIso})",
                normalizedDescription = "ATM Cash Load (${existing.dateIso})",
                debit = 0.0,
                credit = amount,
                balance = newCashBalance,
                category = "Self Transfer",
                fundingSource = "Cash Wallet",
                settledByTxId = existing.id
            )
            database.appendSingleTransaction(cashLoadRecord)
            val updated = database.loadTransactions()
            val cur = _uiState.value.profile.currencySymbol
            _uiState.update {
                it.copy(
                    transactions = updated,
                    statusToast = "Moved ${ExecutiveAnalyticsEngine.formatWholeMoney(cur, amount)} to Cash Wallet (marked Self Transfer to avoid double-counting)."
                )
            }
            recomputeSnapshot()

            val scriptUrl = _uiState.value.profile.appsScriptUrl
            val remoteTab = existing.accountType.sheetTabNameOrNull()
            if (remoteTab != null && scriptUrl.startsWith("https://")) {
                syncClient.postTransactionUpdateToAppsScript(
                    rawUrl = scriptUrl,
                    sheetName = remoteTab,
                    dateIso = existing.dateIso,
                    debit = existing.debit,
                    credit = existing.credit,
                    balance = existing.balance,
                    newDescription = newDesc,
                    newCategory = "Self Transfer",
                    splits = emptyList(),
                    syncSplits = false
                )
            }
        }
    }

    /**
     * 1-tap Shop Credit (Khata) settlement against a Debit Card / Siddhartha / Myra payment row:
     * Marks open Shop Credit items for the chosen shop (or all open items) as settled and marks
     * the bank debit row as Self Transfer so original dated shop purchases are never double-counted.
     */
    fun settleShopCreditWithBankPayment(bankTxId: String, shopName: String? = null) {
        viewModelScope.launch {
            val allTxns = _uiState.value.transactions
            val bankTx = allTxns.firstOrNull { it.id == bankTxId } ?: return@launch
            val isBank = bankTx.accountType == AccountType.DEBIT ||
                bankTx.accountType == AccountType.SIDDHARTHA ||
                bankTx.accountType == AccountType.MYRA_NABIL
            if (!isBank || bankTx.debit <= 0.0) return@launch

            val openItems = allTxns.filter { tx ->
                tx.isUnpaidShopCredit && (shopName == null || tx.fundingSource.trim().ifBlank { "Shop Credit" }.equals(shopName, ignoreCase = true))
            }
            if (openItems.isEmpty()) {
                _uiState.update { it.copy(statusToast = "No unpaid Shop Credit items found to settle.") }
                return@launch
            }
            val settledTotal = DayBookParserAndHygiene.round2(openItems.sumOf { it.debit })
            val shopLabel = shopName?.takeIf { it.isNotBlank() } ?: "Shop Credit"
            val updatedDesc = "$shopLabel (Khata Settled · ${openItems.size} item${if (openItems.size == 1) "" else "s"})"

            database.markTransactionsSettled(
                txIds = openItems.map { it.id },
                settledByTxId = bankTx.id
            )
            database.updateTransactionDetails(
                txId = bankTx.id,
                newDescription = updatedDesc,
                newCategory = "Self Transfer",
                splits = emptyList(),
                txFingerprint = bankTx.fingerprintKey()
            )
            database.markTransactionsSettled(
                txIds = listOf(bankTx.id),
                settledByTxId = DayBookParserAndHygiene.FLAG_SETTLED_SHOP_CREDIT
            )

            val updated = database.loadTransactions()
            val cur = _uiState.value.profile.currencySymbol
            val diff = DayBookParserAndHygiene.round2(bankTx.debit - settledTotal)
            val diffNote = when {
                kotlin.math.abs(diff) < 1.0 -> ""
                diff > 0.0 -> " (${ExecutiveAnalyticsEngine.formatWholeMoney(cur, diff)} extra paid beyond open khata)"
                else -> " (${ExecutiveAnalyticsEngine.formatWholeMoney(cur, -diff)} less than open khata)"
            }
            _uiState.update {
                it.copy(
                    transactions = updated,
                    statusToast = "Settled ${openItems.size} $shopLabel item${if (openItems.size == 1) "" else "s"} (${ExecutiveAnalyticsEngine.formatWholeMoney(cur, settledTotal)})$diffNote — zero double-counting."
                )
            }
            recomputeSnapshot()

            val scriptUrl = _uiState.value.profile.appsScriptUrl
            val remoteTab = bankTx.accountType.sheetTabNameOrNull()
            if (remoteTab != null && scriptUrl.startsWith("https://")) {
                syncClient.postTransactionUpdateToAppsScript(
                    rawUrl = scriptUrl,
                    sheetName = remoteTab,
                    dateIso = bankTx.dateIso,
                    debit = bankTx.debit,
                    credit = bankTx.credit,
                    balance = bankTx.balance,
                    newDescription = updatedDesc,
                    newCategory = "Self Transfer",
                    splits = emptyList(),
                    syncSplits = false
                )
            }
        }
    }

    /**
     * Records an active Nepal C-ASBA IPO Hold (e.g. Rs. 1,000 blocked until allotment)
     * so Net Worth stays accurate without inflating spending or overstating spendable cash.
     */
    fun trackIpoHold(
        companyName: String,
        holdAmount: Double,
        feeAmount: Double = 5.0,
        accountType: AccountType = AccountType.DEBIT,
        appliedDateIso: String = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE),
        sourceTxFingerprint: String = ""
    ) {
        if (holdAmount <= 0.0) return
        viewModelScope.launch {
            val cleanCompany = companyName.trim().ifBlank { "IPO Application" }
            val record = IpoHoldRecord(
                id = "ipo_${UUID.randomUUID().toString().take(8)}",
                companyName = cleanCompany,
                appliedDateIso = appliedDateIso,
                holdAmount = DayBookParserAndHygiene.round2(holdAmount),
                feeAmount = DayBookParserAndHygiene.round2(feeAmount),
                accountType = accountType,
                sourceTxFingerprint = sourceTxFingerprint,
                status = "ACTIVE"
            )
            val updated = (listOf(record) + ipoHoldsCache.filterNot {
                sourceTxFingerprint.isNotBlank() && it.sourceTxFingerprint == sourceTxFingerprint
            }).sortedByDescending { it.appliedDateIso }
            ipoHoldsCache = updated
            database.saveIpoHolds(updated)
            val cur = _uiState.value.profile.currencySymbol
            _uiState.update {
                it.copy(statusToast = "Tracking ${ExecutiveAnalyticsEngine.formatWholeMoney(cur, holdAmount)} IPO Hold for $cleanCompany.")
            }
            recomputeSnapshot()
        }
    }

    /**
     * 1-tap IPO result resolution:
     * allotted = true -> converts blocked cash to IPO Shares Portfolio (asset, zero lifestyle spend).
     * allotted = false -> marks hold Released (unblocked back into bank balance, zero fake income).
     */
    fun resolveIpoHold(holdId: String, allotted: Boolean) {
        viewModelScope.launch {
            val todayIso = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
            val target = ipoHoldsCache.firstOrNull { it.id == holdId } ?: return@launch
            val newStatus = if (allotted) "ALLOTTED" else "RELEASED"
            val updated = ipoHoldsCache.map {
                if (it.id == holdId) it.copy(status = newStatus, resolvedDateIso = todayIso) else it
            }
            ipoHoldsCache = updated
            database.saveIpoHolds(updated)
            val cur = _uiState.value.profile.currencySymbol
            val msg = if (allotted) {
                "${target.companyName} (${ExecutiveAnalyticsEngine.formatWholeMoney(cur, target.holdAmount)}) marked Allotted — moved to IPO Shares Portfolio."
            } else {
                "${target.companyName} (${ExecutiveAnalyticsEngine.formatWholeMoney(cur, target.holdAmount)}) marked Not Allotted — hold released."
            }
            _uiState.update { it.copy(statusToast = msg) }
            recomputeSnapshot()
        }
    }

    /**
     * Creates a Client Pass-Through Deal (e.g. Namaste Travel Pvt Ltd booking) from a bank Credit row:
     * Excludes gross client payment from fake salary/income, reserves Party + Office payable as Escrow
     * out of True Spendable Cash, and tracks only your net margin as Side Income.
     */
    fun createClientDealFromCredit(
        txId: String,
        clientName: String,
        partyName: String,
        expectedPartyPayable: Double,
        expectedOfficeShare: Double
    ) {
        viewModelScope.launch {
            val tx = _uiState.value.transactions.firstOrNull { it.id == txId } ?: return@launch
            if (tx.credit <= 0.0) return@launch
            val dealId = "deal_${UUID.randomUUID().toString().take(8)}"
            val cleanClient = clientName.trim().ifBlank { tx.normalizedDescription.ifBlank { "Client Booking" } }
            val cleanParty = partyName.trim().ifBlank { "Namaste Travel Pvt Ltd" }
            val deal = ClientDealRecord(
                id = dealId,
                clientName = cleanClient,
                partyName = cleanParty,
                createdDateIso = tx.dateIso,
                clientReceived = DayBookParserAndHygiene.round2(tx.credit),
                expectedPartyPayable = DayBookParserAndHygiene.round2(expectedPartyPayable.coerceAtLeast(0.0)),
                expectedOfficeShare = DayBookParserAndHygiene.round2(expectedOfficeShare.coerceAtLeast(0.0)),
                status = if (expectedPartyPayable + expectedOfficeShare <= 0.0) "SETTLED" else "OPEN"
            )
            val updatedDeals = listOf(deal) + clientDealsCache
            clientDealsCache = updatedDeals
            database.saveClientDeals(updatedDeals)
            database.updateTransactionDealLink(
                txId = tx.id,
                dealId = dealId,
                dealRole = "CLIENT_RECEIPT",
                newCategory = "Client Pass-Through"
            )
            val updatedTxns = database.loadTransactions()
            val cur = _uiState.value.profile.currencySymbol
            _uiState.update {
                it.copy(
                    transactions = updatedTxns,
                    statusToast = "Client Deal '$cleanClient': Escrow ${ExecutiveAnalyticsEngine.formatWholeMoney(cur, deal.payableRemaining)} reserved; est. margin ${ExecutiveAnalyticsEngine.formatWholeMoney(cur, deal.projectedNetMargin)}."
                )
            }
            recomputeSnapshot()

            val scriptUrl = _uiState.value.profile.appsScriptUrl
            val remoteTab = tx.accountType.sheetTabNameOrNull()
            if (remoteTab != null && scriptUrl.startsWith("https://")) {
                syncClient.postTransactionUpdateToAppsScript(
                    rawUrl = scriptUrl,
                    sheetName = remoteTab,
                    dateIso = tx.dateIso,
                    debit = tx.debit,
                    credit = tx.credit,
                    balance = tx.balance,
                    newDescription = tx.normalizedDescription.ifBlank { tx.description },
                    newCategory = "Client Pass-Through",
                    splits = emptyList(),
                    syncSplits = false
                )
            }
        }
    }

    /**
     * Links a bank Debit (e.g. Namaste Travel Pvt Ltd remittance or office share) or additional Client Credit
     * to an existing Client Deal so pass-through payments NEVER inflate personal expenses or income.
     */
    fun linkTransactionToClientDeal(txId: String, dealId: String, role: String) {
        viewModelScope.launch {
            val tx = _uiState.value.transactions.firstOrNull { it.id == txId } ?: return@launch
            val existingDeal = clientDealsCache.firstOrNull { it.id == dealId } ?: return@launch
            val amount = if (role == "CLIENT_RECEIPT") tx.credit else tx.debit
            if (amount <= 0.0) return@launch

            val updatedDeal = when (role) {
                "CLIENT_RECEIPT" -> existingDeal.copy(
                    clientReceived = DayBookParserAndHygiene.round2(existingDeal.clientReceived + amount)
                )
                "OFFICE_SHARE" -> existingDeal.copy(
                    actualOfficePaid = DayBookParserAndHygiene.round2(existingDeal.actualOfficePaid + amount)
                )
                else -> existingDeal.copy(
                    actualPartyPaid = DayBookParserAndHygiene.round2(existingDeal.actualPartyPaid + amount)
                )
            }.let { d ->
                if (d.totalActualRemittance >= d.totalExpectedRemittance - 0.5 && d.totalExpectedRemittance > 0.0) {
                    d.copy(status = "SETTLED")
                } else d
            }

            val updatedDeals = clientDealsCache.map { if (it.id == dealId) updatedDeal else it }
            clientDealsCache = updatedDeals
            database.saveClientDeals(updatedDeals)
            database.updateTransactionDealLink(
                txId = tx.id,
                dealId = dealId,
                dealRole = role,
                newCategory = "Client Pass-Through"
            )
            val updatedTxns = database.loadTransactions()
            val cur = _uiState.value.profile.currencySymbol
            _uiState.update {
                it.copy(
                    transactions = updatedTxns,
                    statusToast = "Linked to '${updatedDeal.clientName}' — net profit now ${ExecutiveAnalyticsEngine.formatWholeMoney(cur, updatedDeal.realizedNetMargin)} (excluded from personal spend)."
                )
            }
            recomputeSnapshot()

            val scriptUrl = _uiState.value.profile.appsScriptUrl
            val remoteTab = tx.accountType.sheetTabNameOrNull()
            if (remoteTab != null && scriptUrl.startsWith("https://")) {
                syncClient.postTransactionUpdateToAppsScript(
                    rawUrl = scriptUrl,
                    sheetName = remoteTab,
                    dateIso = tx.dateIso,
                    debit = tx.debit,
                    credit = tx.credit,
                    balance = tx.balance,
                    newDescription = tx.normalizedDescription.ifBlank { tx.description },
                    newCategory = "Client Pass-Through",
                    splits = emptyList(),
                    syncSplits = false
                )
            }
        }
    }

    fun markClientDealSettled(dealId: String) {
        viewModelScope.launch {
            val updatedDeals = clientDealsCache.map {
                if (it.id == dealId) it.copy(status = "SETTLED") else it
            }
            clientDealsCache = updatedDeals
            database.saveClientDeals(updatedDeals)
            _uiState.update { it.copy(statusToast = "Client Deal marked Settled.") }
            recomputeSnapshot()
        }
    }

    /**
     * 1-tap balance calibration anchor (especially for Siddhartha Bank whose emails omit Available Balance).
     */
    fun calibrateBankBalance(accountType: AccountType, targetBalance: Double) {
        viewModelScope.launch {
            val tabName = accountType.sheetTabNameOrNull() ?: return@launch
            val today = LocalDate.now()
            val iso = today.format(DateTimeFormatter.ISO_LOCAL_DATE)
            val sheetDate = "${today.monthValue}/${today.dayOfMonth}/${today.year}"
            val desc = "Balance Anchor (${accountType.displayLabel()} Verified)"
            val anchor = TransactionRecord(
                id = "anchor_${UUID.randomUUID().toString().take(8)}",
                accountType = accountType,
                dateIso = iso,
                rawDate = sheetDate,
                description = desc,
                normalizedDescription = desc,
                debit = 0.0,
                credit = 0.0,
                balance = DayBookParserAndHygiene.round2(targetBalance),
                category = "Self Transfer",
                fundingSource = accountType.displayLabel()
            )
            database.appendSingleTransaction(anchor)
            val updated = database.loadTransactions()
            val cur = _uiState.value.profile.currencySymbol
            _uiState.update {
                it.copy(
                    transactions = updated,
                    statusToast = "${accountType.displayLabel()} anchored to ${ExecutiveAnalyticsEngine.formatMoney(cur, targetBalance)}."
                )
            }
            recomputeSnapshot()

            val scriptUrl = _uiState.value.profile.appsScriptUrl
            if (scriptUrl.startsWith("https://")) {
                syncClient.postCalibrateBalanceToAppsScript(
                    rawUrl = scriptUrl,
                    sheetName = tabName,
                    dateDisplay = sheetDate,
                    targetBalance = targetBalance,
                    description = desc
                )
            }
        }
    }

    fun updateProfile(updated: SecretaryProfile) {
        val prev = _uiState.value.profile
        // Update state synchronously first so immediate follow-up actions (Save & Sync, Check for Updates)
        // always read the freshly edited values without a coroutine race.
        _uiState.update { it.copy(profile = updated, statusToast = "Profile saved.") }
        recomputeSnapshot()
        viewModelScope.launch {
            runCatching { database.saveProfile(updated) }.onFailure { error ->
                _uiState.update {
                    it.copy(statusToast = "Profile save failed: ${error.localizedMessage ?: "secure storage unavailable"}")
                }
            }
        }
        val keyAddedOrChanged = updated.geminiApiKey.trim().isNotEmpty() &&
            (updated.geminiApiKey.trim() != prev.geminiApiKey.trim() ||
                updated.geminiModelName != prev.geminiModelName ||
                updated.monthlySpendBudget != prev.monthlySpendBudget)
        if (keyAddedOrChanged) {
            maybeRefreshGeminiForecastSilent()
        }
    }

    fun updateSsfPlanPreferences(
        targetMonths: Int,
        lumpSum: Double,
        loanRatePct: Double,
        savingsRatePct: Double
    ) {
        val current = _uiState.value.profile
        val updated = current.copy(
            ssfTargetMonths = targetMonths.coerceIn(1, SsfLoanPayoffPlanner.MAX_TARGET_MONTHS),
            ssfPlannedLumpSum = lumpSum.coerceAtLeast(0.0),
            ssfLoanAnnualRatePct = loanRatePct.coerceIn(0.5, 25.0),
            ssfSavingsReturnRatePct = savingsRatePct.coerceIn(0.0, 20.0)
        )
        _uiState.update { it.copy(profile = updated) }
        recomputeSnapshot()
        viewModelScope.launch { database.saveProfile(updated) }
    }

    fun scanDeviceForModels() {
        viewModelScope.launch(Dispatchers.IO) {
            val found = mediaStore.scanKnownModelPaths()
            _uiState.update {
                it.copy(
                    detectedModels = found,
                    statusToast = if (found.isEmpty()) {
                        "No .litertlm files auto-detected. Use 'Pick .litertlm' or place gemma-4-E4B-it.litertlm in ${mediaStore.getAppModelsDirectory().absolutePath}"
                    } else {
                        "Found ${found.size} .litertlm model file(s)."
                    }
                )
            }
        }
    }

    fun selectModelPath(path: String) {
        val updated = _uiState.value.profile.copy(modelPath = path)
        viewModelScope.launch {
            database.saveProfile(updated)
            _uiState.update { it.copy(profile = updated, statusToast = "Selected model: ${File(path).name}") }
        }
    }

    fun importLiteRtModelUri(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(modelImportProgress = "Importing .litertlm model to private app storage...") }
            val result = mediaStore.importLiteRtModel(uri) { copiedMb, totalMb ->
                val msg = if (totalMb != null && totalMb > 0) {
                    "Copying model: $copiedMb MB / $totalMb MB..."
                } else {
                    "Copying model: $copiedMb MB..."
                }
                _uiState.update { it.copy(modelImportProgress = msg) }
            }
            result.onSuccess { absPath ->
                val updated = _uiState.value.profile.copy(modelPath = absPath)
                database.saveProfile(updated)
                val found = withContext(Dispatchers.IO) { mediaStore.scanKnownModelPaths() }
                _uiState.update {
                    it.copy(
                        profile = updated,
                        detectedModels = found,
                        modelImportProgress = null,
                        statusToast = "Model ready at $absPath. Tap 'Load Gemma 4 E4B'."
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        modelImportProgress = null,
                        statusToast = "Model import failed: ${err.localizedMessage}"
                    )
                }
            }
        }
    }

    fun loadGemmaModel() {
        val profile = _uiState.value.profile
        if (profile.modelPath.isBlank()) {
            _uiState.update { it.copy(statusToast = "Select gemma-4-E4B-it.litertlm first.") }
            return
        }
        viewModelScope.launch {
            val res = gemmaEngine.loadModel(profile.modelPath, profile.preferGpuBackend)
            res.onSuccess { label ->
                _uiState.update { it.copy(statusToast = "$label loaded and ready.") }
            }.onFailure { err ->
                _uiState.update { it.copy(statusToast = "Load failed: ${err.localizedMessage}") }
            }
        }
    }

    fun unloadGemmaModel() {
        viewModelScope.launch {
            gemmaEngine.unload()
            _uiState.update { it.copy(statusToast = "Gemma 4 E4B unloaded from memory.") }
        }
    }

    fun testGeminiCloudConnection(apiKeyOverride: String? = null, modelOverride: String? = null) {
        if (_uiState.value.isTestingGeminiKey) return
        val st = _uiState.value
        val key = (apiKeyOverride ?: st.profile.geminiApiKey).trim()
        val model = (modelOverride ?: st.profile.geminiModelName).trim()
        viewModelScope.launch {
            _uiState.update { it.copy(isTestingGeminiKey = true, statusToast = "Testing Gemini API connection...") }
            try {
                val res = geminiCloudAdvisor.testConnection(key, model)
                res.onSuccess { msg ->
                    _uiState.update { it.copy(statusToast = msg) }
                }.onFailure { err ->
                    _uiState.update { it.copy(statusToast = err.localizedMessage ?: "Gemini connection failed") }
                }
            } finally {
                _uiState.update { it.copy(isTestingGeminiKey = false) }
            }
        }
    }

    fun testOpenAiCloudConnection(
        baseUrlOverride: String? = null,
        apiKeyOverride: String? = null,
        modelOverride: String? = null
    ) {
        if (_uiState.value.isTestingOpenAiKey) return
        val st = _uiState.value
        val baseUrl = (baseUrlOverride ?: st.profile.openAiBaseUrl).trim()
        val key = (apiKeyOverride ?: st.profile.openAiApiKey).trim()
        val model = (modelOverride ?: st.profile.openAiModelName).trim()
        viewModelScope.launch {
            _uiState.update { it.copy(isTestingOpenAiKey = true, statusToast = "Testing OpenAI-compatible API...") }
            try {
                val res = openAiCloudAdvisor.testConnection(baseUrl, key, model)
                res.onSuccess { msg ->
                    _uiState.update { it.copy(statusToast = msg) }
                }.onFailure { err ->
                    _uiState.update { it.copy(statusToast = err.localizedMessage ?: "API connection failed") }
                }
            } finally {
                _uiState.update { it.copy(isTestingOpenAiKey = false) }
            }
        }
    }

    private fun createAdvisorActionDelegate(): AdvisorActionDelegate = object : AdvisorActionDelegate {
        override fun runReadOnlySql(sql: String, maxRows: Int): Result<SecretaryDatabase.SqlQueryTable> =
            database.runReadOnlySelectQueryBlocking(sql, maxRows)

        override fun logTransaction(
            description: String,
            amount: Double,
            isDebit: Boolean,
            category: String,
            syncToGoogleSheet: Boolean
        ): Result<String> = logTransaction(
            description = description,
            amount = amount,
            isDebit = isDebit,
            category = category,
            syncToGoogleSheet = syncToGoogleSheet,
            accountType = AccountType.DEBIT,
            fundingSource = ""
        )

        override fun logTransaction(
            description: String,
            amount: Double,
            isDebit: Boolean,
            category: String,
            syncToGoogleSheet: Boolean,
            accountType: AccountType,
            fundingSource: String
        ): Result<String> = runCatching {
            val cleanDesc = DayBookParserAndHygiene.stripSplitTag(description.trim())
            require(cleanDesc.isNotEmpty()) { "Description is required." }
            require(amount.isFinite() && amount > 0.0) { "Amount must be a finite positive number." }

            runBlocking(Dispatchers.IO) {
                val today = LocalDate.now()
                val iso = today.format(DateTimeFormatter.ISO_LOCAL_DATE)
                val sheetDate = "${today.monthValue}/${today.dayOfMonth}/${today.year}"
                val st = _uiState.value
                val effectiveIsDebit = if (accountType == AccountType.WIFE_CASH || accountType == AccountType.SHOP_CREDIT) true else isDebit
                val cleanSource = when (accountType) {
                    AccountType.WIFE_CASH -> fundingSource.trim().ifBlank { "Cash (Wife)" }
                    AccountType.OTHER_BANK -> fundingSource.trim().ifBlank { "Other Bank" }
                    AccountType.CASH_WALLET -> fundingSource.trim().ifBlank { "Cash Wallet" }
                    AccountType.SHOP_CREDIT -> fundingSource.trim().ifBlank { "Shop Credit" }
                    else -> ""
                }
                val scriptUrl = st.profile.appsScriptUrl
                val shouldAttemptRemote = accountType == AccountType.DEBIT && syncToGoogleSheet && scriptUrl.startsWith("https://")
                val remoteRefresh = if (shouldAttemptRemote) {
                    withTimeout(20_000L) { syncClient.syncFromAppsScript(scriptUrl) }
                } else null
                val refreshedBal = remoteRefresh?.getOrNull()?.transactions
                    ?.lastOrNull { it.accountType == AccountType.DEBIT }?.balance
                    ?.takeIf { it.isFinite() }
                    ?: if (remoteRefresh?.isSuccess == true) 0.0 else null
                val preflight = if (accountType == AccountType.DEBIT) {
                    DayBookSyncClient.manualWritePreflight(
                        pushRemote = syncToGoogleSheet,
                        rawUrl = scriptUrl,
                        refreshSucceeded = remoteRefresh?.isSuccess == true
                    )
                } else null
                val nextBal = when (accountType) {
                    AccountType.WIFE_CASH -> 0.0
                    AccountType.CASH_WALLET -> DayBookSyncClient.computeNextBalance(st.snapshot.cashWalletBalance, amount, effectiveIsDebit)
                    AccountType.SHOP_CREDIT -> DayBookParserAndHygiene.round2((st.snapshot.unpaidShopCreditByShop[cleanSource] ?: 0.0) + amount)
                    AccountType.OTHER_BANK -> {
                        val prevOther = st.transactions
                            .lastOrNull {
                                it.accountType == AccountType.OTHER_BANK &&
                                    it.fundingSource.equals(cleanSource, ignoreCase = true)
                            }?.balance ?: 0.0
                        DayBookSyncClient.computeNextBalance(prevOther, amount, effectiveIsDebit)
                    }
                    else -> {
                        val startBal = DayBookSyncClient.resolveStartingBalance(refreshedBal, st.snapshot.debitBalance)
                        DayBookSyncClient.computeNextBalance(startBal, amount, effectiveIsDebit)
                    }
                }
                val abbrev = database.loadAbbreviations().ifEmpty { DayBookParserAndHygiene.defaultAbbreviations() }
                val normalized = DayBookParserAndHygiene.normalizeDescription(cleanDesc, abbrev)
                val resolvedCat = category.trim().ifBlank {
                    DayBookParserAndHygiene.inferCategory(
                        normalized,
                        if (effectiveIsDebit) amount else 0.0,
                        if (!effectiveIsDebit) amount else 0.0
                    )
                }
                val record = TransactionRecord(
                    id = "local_${UUID.randomUUID().toString().take(8)}",
                    accountType = accountType,
                    dateIso = iso,
                    rawDate = sheetDate,
                    description = cleanDesc,
                    normalizedDescription = normalized,
                    debit = if (effectiveIsDebit) amount else 0.0,
                    credit = if (!effectiveIsDebit) amount else 0.0,
                    balance = nextBal,
                    category = resolvedCat,
                    fundingSource = cleanSource
                )
                database.appendSingleTransaction(record)

                var finalBal = nextBal
                val syncNote = if (preflight?.shouldPushRemote == true && remoteRefresh?.isSuccess == true) {
                    val pushRes = withTimeout(20_000L) {
                        syncClient.postTransactionToAppsScript(
                            rawUrl = scriptUrl,
                            sheetName = "Debit Card",
                            dateDisplay = sheetDate,
                            description = cleanDesc,
                            amount = amount,
                            isDebit = effectiveIsDebit,
                            newBalance = nextBal,
                            category = resolvedCat,
                            requestId = record.id,
                            splits = emptyList()
                        )
                    }
                    pushRes.fold(
                        onSuccess = { receipt ->
                            val remoteBal = receipt.balance
                            if (remoteBal != null && remoteBal.isFinite()) {
                                finalBal = remoteBal
                                database.updateTransactionBalance(record.id, remoteBal)
                            }
                            "Synced to Google Sheets."
                        },
                        onFailure = { err ->
                            "Saved locally (Google Sheets push failed: ${err.localizedMessage ?: "error"})."
                        }
                    )
                } else if (accountType != AccountType.DEBIT) {
                    "Saved locally under ${accountType.displayLabel(cleanSource)}."
                } else {
                    preflight?.localOnlyMessage ?: "Saved locally."
                }

                val reloaded = database.loadTransactions()
                withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(transactions = reloaded) }
                    recomputeSnapshot()
                }
                val c = st.profile.currencySymbol
                val kind = if (effectiveIsDebit) "expense" else "income"
                if (accountType == AccountType.WIFE_CASH) {
                    "Logged Cash (Wife) $kind '${record.normalizedDescription}' for ${ExecutiveAnalyticsEngine.formatMoney(c, amount)} ($resolvedCat) on $iso. Primary Debit balance unchanged. $syncNote"
                } else {
                    "Logged ${accountType.displayLabel(cleanSource)} $kind '${record.normalizedDescription}' for ${ExecutiveAnalyticsEngine.formatMoney(c, amount)} ($resolvedCat) on $iso. Balance: ${ExecutiveAnalyticsEngine.formatMoney(c, finalBal)}. $syncNote"
                }
            }
        }

        override fun saveExecutiveNote(note: String, replaceAll: Boolean): Result<String> = runCatching {
            val clean = note.trim()
            require(clean.isNotEmpty()) { "Note cannot be empty." }
            runBlocking(Dispatchers.IO) {
                val current = _uiState.value.profile
                val updatedNotes = if (replaceAll || current.customDossierNotes.isBlank()) {
                    clean.take(2000)
                } else {
                    val lines = current.customDossierNotes.lines().map { it.trim() }.filter { it.isNotEmpty() }
                    val merged = if (lines.any { it.equals(clean, ignoreCase = true) }) {
                        lines
                    } else {
                        lines + "- $clean"
                    }
                    merged.joinToString("\n").takeLast(2000)
                }
                val updatedProfile = current.copy(customDossierNotes = updatedNotes)
                database.saveProfile(updatedProfile)
                withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(profile = updatedProfile) }
                    recomputeSnapshot()
                }
            }
            "Saved to your permanent Executive Memory: \"$clean\"."
        }

        override fun syncDayBookNow(): Result<String> = runCatching {
            runBlocking(Dispatchers.IO) {
                val profile = _uiState.value.profile
                val res = withTimeout(25_000L) {
                    when {
                        profile.appsScriptUrl.startsWith("https://") ->
                            syncClient.syncFromAppsScript(profile.appsScriptUrl)
                        profile.spreadsheetId.isNotBlank() ->
                            syncClient.syncFromPublicSheetCsv(profile.spreadsheetId)
                        else -> Result.failure(IllegalStateException("Google Sheets Apps Script URL is not configured."))
                    }
                }
                val bundle = res.getOrThrow()
                database.saveFinancialBundle(
                    transactions = bundle.transactions,
                    ssf = bundle.ssfSummary,
                    earnings = bundle.earnings,
                    abbreviations = bundle.abbreviations,
                    hygiene = bundle.hygieneReport,
                    hasSplitItemsTab = bundle.hasSplitItemsTab
                )
                val merged = database.loadTransactions()
                withContext(Dispatchers.Main) {
                    lastDayBookSyncMillis = System.currentTimeMillis()
                    ssfCache = bundle.ssfSummary
                    earningsCache = bundle.earnings
                    hygieneCache = bundle.hygieneReport
                    _uiState.update {
                        it.copy(
                            transactions = merged,
                            syncStatusMessage = "Synced ${bundle.hygieneReport.uniqueDebitRows} unique rows (${bundle.hygieneReport.duplicatesRemoved} duplicates filtered)."
                        )
                    }
                    recomputeSnapshot()
                }
                val latestBal = merged.lastOrNull { it.accountType == AccountType.DEBIT }?.balance ?: 0.0
                "Synced Day Book live from Google Sheets: ${merged.size} total transactions (${bundle.hygieneReport.uniqueDebitRows} unique Debit rows). Latest liquid debit balance: ${ExecutiveAnalyticsEngine.formatMoney(profile.currencySymbol, latestBal)}."
            }
        }
    }

    private fun maybeRefreshGeminiForecastSilent() {
        val st = _uiState.value
        val forecast = st.snapshot.forecast ?: return
        if (!st.hasGeminiKey) return
        if (st.isGeneratingForecast) return
        if (st.forecastReport?.isAiGenerated == true && st.forecastReport.dataSignature == forecast.dataSignature) return
        generateGeminiForecast(silent = true)
    }

    fun generateGeminiForecast(silent: Boolean = false) {
        val st = _uiState.value
        if (st.isGeneratingForecast) return
        val forecast = st.snapshot.forecast
        if (forecast == null) {
            if (!silent) {
                _uiState.update { it.copy(forecastError = "Sync your Day Book first to generate predictions.") }
            }
            return
        }
        if (!st.hasGeminiKey) {
            val localReport = CashFlowForecastEngine.buildDeterministicFallbackReport(forecast, st.profile)
            _uiState.update {
                it.copy(
                    forecastReport = localReport,
                    forecastError = if (silent) null else "Showing local forecast. Add your free Gemini API key in Studio to activate Gemini AI insights."
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isGeneratingForecast = true, forecastError = null) }
            try {
                val res = geminiCloudAdvisor.generateFinancialForecast(
                    profile = st.profile,
                    snapshot = st.snapshot,
                    forecast = forecast
                )
                res.onSuccess { report ->
                    database.saveForecastReport(report)
                    _uiState.update {
                        it.copy(
                            forecastReport = report,
                            isGeneratingForecast = false,
                            forecastError = null,
                            statusToast = if (silent) it.statusToast else "Gemini Forecast updated (${report.modelDisplayName})."
                        )
                    }
                }.onFailure { err ->
                    val fallback = st.forecastReport ?: CashFlowForecastEngine.buildDeterministicFallbackReport(forecast, st.profile)
                    _uiState.update {
                        it.copy(
                            forecastReport = fallback,
                            isGeneratingForecast = false,
                            forecastError = if (silent) null else (err.localizedMessage ?: "Gemini forecast request failed.")
                        )
                    }
                }
            } catch (ce: CancellationException) {
                _uiState.update { it.copy(isGeneratingForecast = false) }
                throw ce
            }
        }
    }

    fun generateExecutiveBriefing() {
        if (_uiState.value.isGeneratingBriefing) return

        viewModelScope.launch {
            runWithBusyFlag(
                setBusy = { busy -> _uiState.update { it.copy(isGeneratingBriefing = busy) } }
            ) {
                try {
                    val st = _uiState.value
                    val activeBrain = resolveAdvisorBrain(st.profile, st.engineState.isReady)
                    val prompt = "Deliver my concise Financial Briefing covering: 1) Financial Health & Cash Flow, 2) Daily Spending & Budget Pace, 3) SSF Net Position (if present), and 4) Top 2 concrete financial actions for today."
                    val dossier = ExecutiveAnalyticsEngine.buildGemmaDossier(
                        snapshot = st.snapshot,
                        profile = st.profile,
                        recentTransactions = st.transactions
                    )
                    val toolBox = AdvisorToolBox(
                        snapshot = st.snapshot,
                        profile = st.profile,
                        transactions = st.transactions,
                        actionDelegate = createAdvisorActionDelegate(),
                        onApprovalRequested = ::queuePendingAdvisorAction,
                        earnings = earningsCache
                    )

                    val generatedText: String? = when (activeBrain) {
                        ResolvedAdvisorBrain.GEMINI_CLOUD -> {
                            geminiCloudAdvisor.generateConsultation(
                                profile = st.profile,
                                compactContextHeader = dossier.take(1600),
                                recentTurns = emptyList(),
                                userQuestion = prompt,
                                toolBox = toolBox
                            ).getOrNull()?.text ?: if (st.engineState.isReady) {
                                gemmaEngine.generateConsultation(
                                    profile = st.profile,
                                    dossierContext = dossier,
                                    recentHistorySummary = "",
                                    userPrompt = prompt,
                                    toolBox = toolBox,
                                    onTokenChunk = { partial ->
                                        val corpus = "$dossier\n${toolBox.executedReferenceCorpus()}"
                                        _uiState.update {
                                            it.copy(
                                                briefingText = ExecutiveAnalyticsEngine.sanitizeGemmaNumericGlitches(
                                                    raw = partial,
                                                    referenceText = corpus,
                                                    strictReferenceGrounding = true,
                                                    isStreamingPartial = true,
                                                    currencySymbol = st.profile.currencySymbol
                                                )
                                            )
                                        }
                                    }
                                ).getOrNull()?.text?.let {
                                    val corpus = "$dossier\n${toolBox.executedReferenceCorpus()}"
                                    ExecutiveAnalyticsEngine.sanitizeGemmaNumericGlitches(
                                        raw = it,
                                        referenceText = corpus,
                                        strictReferenceGrounding = true,
                                        currencySymbol = st.profile.currencySymbol
                                    )
                                }
                            } else null
                        }
                        ResolvedAdvisorBrain.OPENAI_COMPATIBLE -> {
                            openAiCloudAdvisor.generateConsultation(
                                profile = st.profile,
                                compactContextHeader = dossier.take(1600),
                                recentTurns = emptyList(),
                                userQuestion = prompt,
                                toolBox = toolBox
                            ).getOrNull()?.text
                        }
                        ResolvedAdvisorBrain.LOCAL_LITERT -> {
                            gemmaEngine.generateConsultation(
                                profile = st.profile,
                                dossierContext = dossier,
                                recentHistorySummary = "",
                                userPrompt = prompt,
                                toolBox = toolBox,
                                onTokenChunk = { partial ->
                                    val corpus = "$dossier\n${toolBox.executedReferenceCorpus()}"
                                    _uiState.update {
                                        it.copy(
                                            briefingText = ExecutiveAnalyticsEngine.sanitizeGemmaNumericGlitches(
                                                raw = partial,
                                                referenceText = corpus,
                                                strictReferenceGrounding = true,
                                                isStreamingPartial = true,
                                                currencySymbol = st.profile.currencySymbol
                                            )
                                        )
                                    }
                                }
                            ).getOrNull()?.text?.let {
                                val corpus = "$dossier\n${toolBox.executedReferenceCorpus()}"
                                ExecutiveAnalyticsEngine.sanitizeGemmaNumericGlitches(
                                    raw = it,
                                    referenceText = corpus,
                                    strictReferenceGrounding = true,
                                    currencySymbol = st.profile.currencySymbol
                                )
                            }
                        }
                        ResolvedAdvisorBrain.DETERMINISTIC -> null
                    }

                    val finalBrief = generatedText?.takeIf { it.isNotBlank() }
                        ?: ExecutiveAnalyticsEngine.buildDeterministicBriefing(st.snapshot, st.profile)
                    database.saveLatestBriefing(finalBrief)
                    _uiState.update { it.copy(briefingText = finalBrief) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (err: Throwable) {
                    _uiState.update { it.copy(statusToast = "Briefing failed: ${err.localizedMessage ?: "Unknown error"}") }
                }
            }
        }
    }

    private fun queuePendingAdvisorAction(action: PendingAdvisorAction) {
        _uiState.update { state ->
            if (state.pendingAdvisorActions.any {
                    it.id == action.id || (it.toolName == action.toolName && it.argumentsJson == action.argumentsJson)
                }) state
            else state.copy(pendingAdvisorActions = state.pendingAdvisorActions + action)
        }
    }

    fun dismissPendingAdvisorAction(actionId: String) {
        _uiState.update { state ->
            state.copy(pendingAdvisorActions = state.pendingAdvisorActions.filterNot { it.id == actionId })
        }
    }

    fun approvePendingAdvisorAction(actionId: String) {
        val action = _uiState.value.pendingAdvisorActions.firstOrNull { it.id == actionId } ?: return
        if (actionId in _uiState.value.executingAdvisorActionIds) return
        _uiState.update { state -> state.copy(executingAdvisorActionIds = state.executingAdvisorActionIds + actionId) }

        viewModelScope.launch {
            val result = advisorActionMutex.withLock {
                val stateAtApproval = _uiState.value
                runCatching {
                    withContext(Dispatchers.IO) {
                        AdvisorToolBox(
                            snapshot = stateAtApproval.snapshot,
                            profile = stateAtApproval.profile,
                            transactions = stateAtApproval.transactions,
                            actionDelegate = createAdvisorActionDelegate(),
                            earnings = earningsCache
                        ).executeApprovedTool(action.toolName, action.argumentsJson)
                    }
                }
            }
            val resultObject = result.getOrNull()?.let {
                runCatching { actionResultJson.parseToJsonElement(it).jsonObject }.getOrNull()
            }
            val succeeded = resultObject?.get("ok")?.jsonPrimitive?.booleanOrNull == true
            val detail = resultObject?.get("message")?.jsonPrimitive?.content
                ?: resultObject?.get("error")?.jsonPrimitive?.content
                ?: result.exceptionOrNull()?.localizedMessage
                ?: "The action returned no status."
            val reply = ChatMessage(
                id = "a_${UUID.randomUUID().toString().take(8)}",
                role = ChatRole.ASSISTANT,
                content = if (succeeded) "Done — $detail" else "I couldn't complete that action: $detail",
                engineTag = "Approved Action"
            )
            runCatching { database.saveChatMessage(reply) }
            _uiState.update { state ->
                state.copy(
                    chatMessages = state.chatMessages + reply,
                    pendingAdvisorActions = state.pendingAdvisorActions.filterNot { it.id == actionId },
                    executingAdvisorActionIds = state.executingAdvisorActionIds - actionId,
                    statusToast = if (succeeded) detail else "Action failed: $detail"
                )
            }
        }
    }

    fun sendConsultationMessage(userText: String) {
        val trimmed = userText.trim()
        if (trimmed.isEmpty() || _uiState.value.isGeneratingChat) return

        generationJob?.cancel()
        generationJob = viewModelScope.launch {
            val userMsg = ChatMessage(
                id = "u_${UUID.randomUUID().toString().take(8)}",
                role = ChatRole.USER,
                content = trimmed
            )
            database.saveChatMessage(userMsg)
            val updatedHistory = _uiState.value.chatMessages + userMsg
            _uiState.update {
                it.copy(
                    chatMessages = updatedHistory,
                    isGeneratingChat = true,
                    isThinkingChat = true,
                    advisorThinkingStatus = "Analyzing your request...",
                    streamingReply = ""
                )
            }

            val st = _uiState.value
            val recentContextHint = updatedHistory.dropLast(1).takeLast(3).joinToString(" ") { m ->
                m.content.take(260)
            }
            val ledgerQueryMatch = LedgerQueryEngine.tryAnswerQuery(
                userQuery = trimmed,
                transactions = st.transactions,
                currency = st.profile.currencySymbol
            )
            val verifiedFacts = ExecutiveAnalyticsEngine.buildVerifiedFactsBlock(
                userQuery = trimmed,
                snapshot = st.snapshot,
                profile = st.profile,
                transactions = st.transactions,
                recentContextHint = recentContextHint
            )
            try {
                val activeBrain = resolveAdvisorBrain(st.profile, st.engineState.isReady)
                val isCloudBrain = activeBrain == ResolvedAdvisorBrain.GEMINI_CLOUD ||
                    activeBrain == ResolvedAdvisorBrain.OPENAI_COMPATIBLE

                // For Offline/Deterministic modes, answer explicit "exact amount only" and pure factual
                // ledger total lookups immediately from verified local ledger math (instant, zero FP16
                // digit glitches). For Cloud Assistants, let the frontier model run SQL/action tools directly!
                if (!isCloudBrain &&
                    ledgerQueryMatch != null &&
                    ledgerQueryMatch.entryCount > 0 &&
                    (ledgerQueryMatch.exactOnlyMode || LedgerQueryEngine.isPureFactualLookupRequest(trimmed))
                ) {
                    val exactMsg = ChatMessage(
                        id = "a_${UUID.randomUUID().toString().take(8)}",
                        role = ChatRole.ASSISTANT,
                        content = ledgerQueryMatch.conciseAnswer,
                        engineTag = "Verified Exact Ledger"
                    )
                    database.saveChatMessage(exactMsg)
                    _uiState.update {
                        it.copy(
                            chatMessages = it.chatMessages + exactMsg,
                            isGeneratingChat = false,
                            isThinkingChat = false,
                            advisorThinkingStatus = null,
                            streamingReply = ""
                        )
                    }
                    return@launch
                }

                val historyTurns = updatedHistory.dropLast(1).takeLast(6).map { m ->
                    val cleanedText = m.content
                        .replace(Regex("\\*\\*Verified Figures\\*\\*\\s*"), "")
                        .replace(Regex("\\*\\*[A-Za-z]+'s Advice\\*\\*\\s*"), "")
                        .trim()
                    AdvisorTurnHistoryItem(role = m.role, text = cleanedText)
                }
                val actionDelegate = createAdvisorActionDelegate()
                val toolBox = AdvisorToolBox(
                    snapshot = st.snapshot,
                    profile = st.profile,
                    transactions = st.transactions,
                    actionDelegate = actionDelegate,
                    onToolExecuting = { status ->
                        _uiState.update { it.copy(advisorThinkingStatus = status) }
                    },
                    onApprovalRequested = ::queuePendingAdvisorAction,
                    earnings = earningsCache
                )

                var cloudFallbackNote: String? = null
                if (isCloudBrain) {
                    val compactHeader = buildString {
                        appendLine("Client: ${st.profile.userName} | Currency: ${st.profile.currencySymbol} | Active Month: ${st.snapshot.currentMonthKey}")
                        appendLine("Live Balances: Cumulative Liquid ${ExecutiveAnalyticsEngine.formatMoney(st.profile.currencySymbol, st.snapshot.cumulativeLiquidBalance)} (Nabil ${ExecutiveAnalyticsEngine.formatMoney(st.profile.currencySymbol, st.snapshot.debitBalance)}, SBL ${ExecutiveAnalyticsEngine.formatMoney(st.profile.currencySymbol, st.snapshot.siddharthaBalance)}, Myra ${ExecutiveAnalyticsEngine.formatMoney(st.profile.currencySymbol, st.snapshot.myraNabilBalance)}) | Credit Card ${ExecutiveAnalyticsEngine.formatMoney(st.profile.currencySymbol, st.snapshot.creditCardBalance)} | Investable Surplus ${ExecutiveAnalyticsEngine.formatMoney(st.profile.currencySymbol, st.snapshot.investableSurplus)}")
                        appendLine("Ledger Rows Synced: ${st.transactions.size} | Monthly Budget Used: ${st.snapshot.budgetUsedPercent.toInt()}% | Today Spend: ${ExecutiveAnalyticsEngine.formatMoney(st.profile.currencySymbol, st.snapshot.todaySpend)}")
                        if (st.profile.appsScriptUrl.startsWith("https://")) {
                            appendLine("Google Sheets Live Sync: Configured (use sync_day_book_now if user asks to re-check or refresh Google Sheets)")
                        }
                    }
                    val cloudResult = when (activeBrain) {
                        ResolvedAdvisorBrain.GEMINI_CLOUD -> geminiCloudAdvisor.generateConsultation(
                            profile = st.profile,
                            compactContextHeader = compactHeader,
                            recentTurns = historyTurns,
                            userQuestion = trimmed,
                            toolBox = toolBox,
                            onStatusUpdate = { status ->
                                _uiState.update { it.copy(advisorThinkingStatus = status) }
                            }
                        )
                        ResolvedAdvisorBrain.OPENAI_COMPATIBLE -> openAiCloudAdvisor.generateConsultation(
                            profile = st.profile,
                            compactContextHeader = compactHeader,
                            recentTurns = historyTurns,
                            userQuestion = trimmed,
                            toolBox = toolBox,
                            onStatusUpdate = { status ->
                                _uiState.update { it.copy(advisorThinkingStatus = status) }
                            }
                        )
                        ResolvedAdvisorBrain.LOCAL_LITERT, ResolvedAdvisorBrain.DETERMINISTIC ->
                            Result.failure(IllegalStateException("No cloud brain active"))
                    }
                    if (cloudResult.isSuccess) {
                        val out = cloudResult.getOrThrow()
                        val assistantMsg = ChatMessage(
                            id = "a_${UUID.randomUUID().toString().take(8)}",
                            role = ChatRole.ASSISTANT,
                            content = out.text,
                            engineTag = out.engineTag,
                            tokensPerSec = out.tokensPerSec
                        )
                        database.saveChatMessage(assistantMsg)
                        _uiState.update {
                            it.copy(
                                chatMessages = it.chatMessages + assistantMsg,
                                isGeneratingChat = false,
                                isThinkingChat = false,
                                advisorThinkingStatus = null,
                                streamingReply = ""
                            )
                        }
                        return@launch
                    } else {
                        cloudFallbackNote = cloudResult.exceptionOrNull()?.localizedMessage ?: "Cloud Assistant unavailable"
                    }
                }

                if (st.engineState.isReady && (activeBrain == ResolvedAdvisorBrain.LOCAL_LITERT || cloudFallbackNote != null)) {
                    val hasDirectVerifiedMatch = (ledgerQueryMatch != null && ledgerQueryMatch.entryCount > 0) ||
                        (ExecutiveAnalyticsEngine.isSsfLoanQuery(trimmed, recentContextHint, st.snapshot) &&
                            SsfLoanPayoffPlanner.parseCustomQuery(trimmed) != null)
                    val verifiedHeader = if (hasDirectVerifiedMatch) {
                        "**Verified Figures**\n$verifiedFacts\n\n**${st.profile.secretaryName}'s Advice**\n"
                    } else {
                        ""
                    }
                    if (verifiedHeader.isNotEmpty()) {
                        _uiState.update { it.copy(streamingReply = verifiedHeader) }
                    }

                    val dossier = ExecutiveAnalyticsEngine.buildGemmaDossier(
                        snapshot = st.snapshot,
                        profile = st.profile,
                        recentTransactions = st.transactions,
                        userQuery = trimmed,
                        recentContextHint = recentContextHint
                    )
                    val adviceMarker = "**${st.profile.secretaryName}'s Advice**"
                    val recentTurnsSummary = updatedHistory.dropLast(1).takeLast(4).joinToString("\n") { m ->
                        val speaker = if (m.role == ChatRole.USER) "Client" else st.profile.secretaryName
                        val snippet = if (m.role == ChatRole.ASSISTANT && m.content.contains(adviceMarker)) {
                            m.content.substringAfter(adviceMarker).trim()
                        } else {
                            m.content.trim()
                        }.replace(Regex("\\s+"), " ").take(200)
                        "$speaker: $snippet"
                    }

                    val groundedPrompt = buildString {
                        appendLine("Client question: $trimmed")
                        if (hasDirectVerifiedMatch) {
                            appendLine()
                            appendLine("NOTE: Exact verified figures for this specific query are already displayed right above your reply. Add ONLY 1–2 concise, directly relevant insights or next actions — do NOT repeat unrelated sections or invent extra figures.")
                        } else {
                            appendLine()
                            appendLine("Use the available local tools (`query_ledger_totals`, `search_transactions`, `run_sql_query`, `get_balance_sheet`, `get_ssf_payoff_plan`, or action tools like `log_expense_or_income`, `remember_preference_or_note`, `sync_day_book_now`) whenever needed. Answer the client's exact request directly.")
                        }
                    }

                    val localToolBox = AdvisorToolBox(
                        snapshot = st.snapshot,
                        profile = st.profile,
                        transactions = st.transactions,
                        actionDelegate = actionDelegate,
                        onToolExecuting = { status ->
                            _uiState.update { it.copy(advisorThinkingStatus = status) }
                        },
                        onApprovalRequested = ::queuePendingAdvisorAction,
                        earnings = earningsCache
                    )
                    val result = gemmaEngine.generateConsultation(
                        profile = st.profile,
                        dossierContext = dossier,
                        recentHistorySummary = recentTurnsSummary,
                        userPrompt = groundedPrompt,
                        recentTurns = historyTurns,
                        toolBox = localToolBox,
                        onTokenChunk = { partial ->
                            val referenceCorpus = "$verifiedFacts\n$dossier\n${localToolBox.executedReferenceCorpus()}"
                            val cleaned = ExecutiveAnalyticsEngine.sanitizeGemmaNumericGlitches(
                                raw = partial,
                                referenceText = referenceCorpus,
                                strictReferenceGrounding = true,
                                isStreamingPartial = true,
                                currencySymbol = st.profile.currencySymbol,
                                hasVerifiedHeaderAbove = hasDirectVerifiedMatch
                            )
                            _uiState.update {
                                it.copy(
                                    isThinkingChat = cleaned.isBlank(),
                                    streamingReply = verifiedHeader + cleaned
                                )
                            }
                        }
                    )

                    val assistantMsg = result.fold(
                        onSuccess = { out ->
                            val referenceCorpus = "$verifiedFacts\n$dossier\n${localToolBox.executedReferenceCorpus()}"
                            val audit = ExecutiveAnalyticsEngine.auditAndSanitizeGemmaOutput(
                                raw = out.text,
                                referenceText = referenceCorpus,
                                strictReferenceGrounding = true,
                                isStreamingPartial = false,
                                currencySymbol = st.profile.currencySymbol,
                                hasVerifiedHeaderAbove = hasDirectVerifiedMatch,
                                maxPlausibleEntryCount = (st.transactions.size * 2).coerceAtLeast(250)
                            )
                            android.util.Log.i(
                                "ClaraOfflineAI",
                                "engine=${out.engineTag} tokPerSec=${out.tokensPerSec} tools=${out.toolsUsed} hasDirect=$hasDirectVerifiedMatch auditFail=${audit.hasIntegrityFailure} unverified=${audit.unverifiedCurrencyCount} corrupt=${audit.hasCorruptedNumericToken} rawLen=${out.text.length}"
                            )
                            val fallbackPrefix = cloudFallbackNote?.let { "(Cloud fallback: $it)\n\n" }.orEmpty()
                            val guardedMessage = when {
                                audit.hasIntegrityFailure && localToolBox.executedCalls().isNotEmpty() -> {
                                    val exactToolsSummary = localToolBox.formatExecutedCallsForUser()
                                    ChatMessage(
                                        id = "a_${UUID.randomUUID().toString().take(8)}",
                                        role = ChatRole.ASSISTANT,
                                        content = "$fallbackPrefix$exactToolsSummary",
                                        engineTag = "Verified Local Tool Output",
                                        tokensPerSec = out.tokensPerSec
                                    )
                                }
                                audit.hasIntegrityFailure && hasDirectVerifiedMatch -> {
                                    ChatMessage(
                                        id = "a_${UUID.randomUUID().toString().take(8)}",
                                        role = ChatRole.ASSISTANT,
                                        content = "$fallbackPrefix**Verified Figures**\n$verifiedFacts",
                                        engineTag = "Verified Exact Ledger",
                                        tokensPerSec = out.tokensPerSec
                                    )
                                }
                                audit.hasIntegrityFailure -> {
                                    val detReply = ExecutiveAnalyticsEngine.buildDeterministicReply(
                                        userQuery = trimmed,
                                        snapshot = st.snapshot,
                                        profile = st.profile,
                                        transactions = st.transactions,
                                        recentContextHint = recentContextHint
                                    )
                                    ChatMessage(
                                        id = "a_${UUID.randomUUID().toString().take(8)}",
                                        role = ChatRole.ASSISTANT,
                                        content = "$fallbackPrefix$detReply",
                                        engineTag = "Verified Deterministic"
                                    )
                                }
                                else -> {
                                    val cleanedAdvice = audit.sanitizedText.trim()
                                    val toolBadge = when {
                                        out.toolsUsed.isNotEmpty() ->
                                            " · ${out.toolsUsed.size} Tool${if (out.toolsUsed.size == 1) "" else "s"}"
                                        hasDirectVerifiedMatch -> " · Grounded"
                                        else -> ""
                                    }
                                    ChatMessage(
                                        id = "a_${UUID.randomUUID().toString().take(8)}",
                                        role = ChatRole.ASSISTANT,
                                        content = "$fallbackPrefix$verifiedHeader$cleanedAdvice",
                                        engineTag = "${out.engineTag}$toolBadge",
                                        tokensPerSec = out.tokensPerSec
                                    )
                                }
                            }
                            guardedMessage
                        },
                        onFailure = { err ->
                            ChatMessage(
                                id = "a_${UUID.randomUUID().toString().take(8)}",
                                role = ChatRole.ASSISTANT,
                                content = "$verifiedFacts\n\n(Local model note: ${err.localizedMessage})",
                                engineTag = "Verified Deterministic"
                            )
                        }
                    )

                    database.saveChatMessage(assistantMsg)
                    _uiState.update {
                        it.copy(
                            chatMessages = it.chatMessages + assistantMsg,
                            isGeneratingChat = false,
                            isThinkingChat = false,
                            advisorThinkingStatus = null,
                            streamingReply = ""
                        )
                    }
                } else {
                    val replyText = ExecutiveAnalyticsEngine.buildDeterministicReply(
                        userQuery = trimmed,
                        snapshot = st.snapshot,
                        profile = st.profile,
                        transactions = st.transactions,
                        recentContextHint = recentContextHint
                    )
                    val finalContent = if (cloudFallbackNote != null) {
                        "$replyText\n\n(Cloud note: $cloudFallbackNote)"
                    } else replyText
                    val assistantMsg = ChatMessage(
                        id = "a_${UUID.randomUUID().toString().take(8)}",
                        role = ChatRole.ASSISTANT,
                        content = finalContent,
                        engineTag = "Deterministic Consultant"
                    )
                    database.saveChatMessage(assistantMsg)
                    _uiState.update {
                        it.copy(
                            chatMessages = it.chatMessages + assistantMsg,
                            isGeneratingChat = false,
                            isThinkingChat = false,
                            advisorThinkingStatus = null,
                            streamingReply = ""
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                val fallbackMsg = ChatMessage(
                    id = "a_${UUID.randomUUID().toString().take(8)}",
                    role = ChatRole.ASSISTANT,
                    content = "$verifiedFacts\n\n(Recovered via Verified Deterministic Engine: ${t.localizedMessage ?: "temporary runtime error"})",
                    engineTag = "Verified Deterministic"
                )
                runCatching { database.saveChatMessage(fallbackMsg) }
                _uiState.update {
                    it.copy(
                        chatMessages = it.chatMessages + fallbackMsg,
                        isGeneratingChat = false,
                        isThinkingChat = false,
                        advisorThinkingStatus = null,
                        streamingReply = ""
                    )
                }
            } finally {
                _uiState.update {
                    if (it.isGeneratingChat || it.isThinkingChat || it.streamingReply.isNotEmpty() || it.advisorThinkingStatus != null) {
                        it.copy(isGeneratingChat = false, isThinkingChat = false, advisorThinkingStatus = null, streamingReply = "")
                    } else {
                        it
                    }
                }
            }
        }
    }

    fun stopGeneration() {
        generationJob?.cancel()
        generationJob = null
        val partial = _uiState.value.streamingReply.trim()
        if (partial.isNotEmpty()) {
            viewModelScope.launch {
                val partialMsg = ChatMessage(
                    id = "a_${UUID.randomUUID().toString().take(8)}",
                    role = ChatRole.ASSISTANT,
                    content = "$partial [stopped]",
                    engineTag = _uiState.value.engineState.activeBackendLabel
                )
                database.saveChatMessage(partialMsg)
                _uiState.update {
                    it.copy(
                        chatMessages = it.chatMessages + partialMsg,
                        isGeneratingChat = false,
                        isThinkingChat = false,
                        streamingReply = ""
                    )
                }
            }
        } else {
            _uiState.update { it.copy(isGeneratingChat = false, isThinkingChat = false, streamingReply = "") }
        }
    }

    fun clearChatHistory() {
        viewModelScope.launch {
            database.clearChatHistory()
            _uiState.update {
                it.copy(
                    chatMessages = emptyList(),
                    pendingAdvisorActions = emptyList(),
                    streamingReply = ""
                )
            }
        }
    }

    fun checkForOtaUpdate(silent: Boolean = false) {
        if (BuildConfig.DEBUG) {
            if (!silent) _uiState.update { it.copy(statusToast = "OTA checks are disabled in debug builds.") }
            return
        }
        val profile = _uiState.value.profile
        if (_uiState.value.otaState.isChecking) return
        viewModelScope.launch {
            try {
                _uiState.update {
                    it.copy(
                        otaState = it.otaState.copy(
                            isChecking = true,
                            statusMessage = if (silent) it.otaState.statusMessage else "Checking GitHub Releases..."
                        )
                    )
                }
                val result = otaManager.checkForUpdate(
                    repoSlug = profile.githubRepo,
                    currentVersionName = BuildConfig.VERSION_NAME,
                    githubToken = profile.githubToken
                )
                result.onSuccess { release ->
                    val needsInstallPermission = !otaManager.canRequestPackageInstalls()
                    val staleCachedPath = _uiState.updateAndGetResult { current ->
                        val oldOtaState = current.otaState
                        val updatedOtaState = oldOtaState.withAvailableRelease(release).copy(
                            isChecking = false,
                            needsInstallPermission = needsInstallPermission,
                            statusMessage = when {
                                release != null -> {
                                    val sizeLabel = if (release.apkSizeBytes > 0L) {
                                        " (${release.apkSizeBytes / (1024L * 1024L)} MB)"
                                    } else {
                                        " (SHA-256 verified)"
                                    }
                                    "Update v${release.versionName} is ready$sizeLabel."
                                }
                                !silent -> "You are on the latest version (v${BuildConfig.VERSION_NAME})."
                                else -> null
                            }
                        )
                        val stalePath = oldOtaState.downloadedApkPath
                            .takeIf { it != updatedOtaState.downloadedApkPath }
                        current.copy(otaState = updatedOtaState) to stalePath
                    }
                    otaManager.deleteCachedApk(staleCachedPath)
                }.onFailure { err ->
                    _uiState.update {
                        it.copy(
                            otaState = it.otaState.copy(
                                isChecking = false,
                                statusMessage = if (silent) null else (err.localizedMessage ?: "Update check failed.")
                            )
                        )
                    }
                }
            } finally {
                _uiState.update { current ->
                    if (!current.otaState.isChecking) current else {
                        current.copy(otaState = current.otaState.copy(isChecking = false))
                    }
                }
            }
        }
    }

    fun downloadAndInstallOtaUpdate(
        onLaunchInstaller: (File) -> Unit,
        onNeedInstallPermission: () -> Unit
    ) {
        if (BuildConfig.DEBUG) {
            _uiState.update { it.copy(statusToast = "OTA installation is disabled in debug builds.") }
            return
        }
        val st = _uiState.value
        val release = st.otaState.availableRelease ?: return
        if (st.otaState.isDownloading) return
        val requestedReleaseIdentity = OtaUpdateManager.releaseIdentity(release)

        viewModelScope.launch {
            if (_uiState.value.otaState.availableRelease?.let { OtaUpdateManager.releaseIdentity(it) } != requestedReleaseIdentity) {
                return@launch
            }

            try {
                val currentOtaState = _uiState.value.otaState
                val existingPath = currentOtaState.downloadedApkPath
                _uiState.update {
                    it.copy(
                        otaState = it.otaState.copy(
                            isDownloading = true,
                            statusMessage = if (existingPath != null) "Verifying downloaded APK..." else "Downloading v${release.versionName}..."
                        )
                    )
                }

                val cachedReleaseMatches = currentOtaState.downloadedApkReleaseIdentity == requestedReleaseIdentity
                if (existingPath != null && cachedReleaseMatches &&
                    otaManager.verifyCachedApk(File(existingPath), release)
                ) {
                    if (_uiState.value.otaState.availableRelease?.let { OtaUpdateManager.releaseIdentity(it) } != requestedReleaseIdentity) {
                        return@launch
                    }
                    val canInstall = otaManager.canRequestPackageInstalls()
                    _uiState.update {
                        it.copy(
                            otaState = it.otaState.copy(
                                needsInstallPermission = !canInstall,
                                statusMessage = if (canInstall) {
                                    "Verified APK ready. Opening Android installer..."
                                } else {
                                    "Verified APK downloaded. Allow 'Install unknown apps' for Clara, then tap Install."
                                }
                            )
                        )
                    }
                    if (canInstall) onLaunchInstaller(File(existingPath)) else onNeedInstallPermission()
                    return@launch
                }

                if (existingPath != null) {
                    otaManager.deleteCachedApk(existingPath)
                    _uiState.update {
                        it.copy(
                            otaState = it.otaState.copy(
                                downloadedApkPath = null,
                                downloadedApkReleaseIdentity = null
                            )
                        )
                    }
                }

                if (_uiState.value.otaState.availableRelease?.let { OtaUpdateManager.releaseIdentity(it) } != requestedReleaseIdentity) {
                    return@launch
                }
                _uiState.update {
                    it.copy(
                        otaState = it.otaState.copy(
                            downloadProgress = 0f,
                            statusMessage = "Downloading v${release.versionName}..."
                        )
                    )
                }

                val res = otaManager.downloadReleaseApk(
                    release = release,
                    githubToken = st.profile.githubToken,
                    onProgress = { pct ->
                        _uiState.update { cur ->
                            cur.copy(otaState = cur.otaState.copy(downloadProgress = pct))
                        }
                    }
                )
                res.onSuccess { apkFile ->
                    val currentReleaseIdentity = _uiState.value.otaState.availableRelease
                        ?.let { OtaUpdateManager.releaseIdentity(it) }
                    if (currentReleaseIdentity != requestedReleaseIdentity) {
                        otaManager.deleteCachedApk(apkFile.absolutePath)
                        _uiState.update {
                            it.copy(
                                otaState = it.otaState.copy(
                                    downloadProgress = 0f,
                                    downloadedApkPath = null,
                                    downloadedApkReleaseIdentity = null,
                                    statusMessage = "Release changed during download. Check for updates again."
                                )
                            )
                        }
                        return@onSuccess
                    }
                    val canInstall = otaManager.canRequestPackageInstalls()
                    _uiState.update {
                        it.copy(
                            otaState = it.otaState.copy(
                                downloadProgress = 1f,
                                downloadedApkPath = apkFile.absolutePath,
                                downloadedApkReleaseIdentity = requestedReleaseIdentity,
                                needsInstallPermission = !canInstall,
                                statusMessage = if (canInstall) {
                                    "Verified APK ready. Opening Android installer..."
                                } else {
                                    "Verified APK downloaded. Allow 'Install unknown apps' for Clara, then tap Install."
                                }
                            )
                        )
                    }
                    if (canInstall) onLaunchInstaller(apkFile) else onNeedInstallPermission()
                }.onFailure { err ->
                    _uiState.update {
                        it.copy(
                            otaState = it.otaState.copy(
                                statusMessage = "Download failed: ${err.localizedMessage ?: "Unknown error."}"
                            )
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Exception) {
                _uiState.update {
                    it.copy(
                        otaState = it.otaState.copy(
                            statusMessage = "Download failed: ${err.localizedMessage ?: "Unknown error."}"
                        )
                    )
                }
            } finally {
                _uiState.update { current ->
                    val completedOtaState = current.otaState.withDownloadFinished()
                    if (completedOtaState == current.otaState) current else current.copy(otaState = completedOtaState)
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            shutdownViewModelResources(
                unloadGemma = { gemmaEngine.unload() },
                closeDatabase = { database.close() }
            )
        }
    }
}
