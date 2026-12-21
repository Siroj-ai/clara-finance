package com.personalsecretary.app

import android.content.ComponentCallbacks2
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.personalsecretary.app.data.DayBookParserAndHygiene
import com.personalsecretary.app.ui.components.BalanceGapDetailsDialog
import com.personalsecretary.app.ui.enumStateSaver
import com.personalsecretary.app.ui.screens.AddTransactionDialog
import com.personalsecretary.app.ui.screens.ClaraScreen
import com.personalsecretary.app.ui.screens.LedgerScreen
import com.personalsecretary.app.ui.screens.LedgerSection
import com.personalsecretary.app.ui.screens.PulseScreen
import com.personalsecretary.app.ui.screens.StudioScreen
import com.personalsecretary.app.ui.theme.ClaraAtelierTheme
import com.personalsecretary.app.ui.theme.CobaltPrimary
import com.personalsecretary.app.ui.theme.InkPrimary
import com.personalsecretary.app.ui.theme.IrisGlow
import com.personalsecretary.app.ui.theme.LinenCanvas
import com.personalsecretary.app.ui.theme.MutedOnInk
import com.personalsecretary.app.ui.theme.PaperOnInk
import com.personalsecretary.app.ui.theme.PaperSurface
import com.personalsecretary.app.ui.theme.SapphireMid
import com.personalsecretary.app.ui.theme.UltramarineDeep
import com.personalsecretary.app.viewmodel.SecretaryViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

private enum class AtelierDestination(val label: String, val icon: ImageVector) {
    PULSE("Pulse", Icons.Rounded.Insights),
    LEDGER("Ledger", Icons.AutoMirrored.Rounded.ReceiptLong),
    CLARA("Clara", Icons.Rounded.AutoAwesome),
    STUDIO("Studio", Icons.Rounded.Tune)
}

class MainActivity : ComponentActivity() {

    private val viewModel: SecretaryViewModel by viewModels()
    private val _requestedTab = MutableStateFlow<String?>(null)
    private val requestedTab: StateFlow<String?> = _requestedTab.asStateFlow()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleNotificationNavigationIntent(intent)
        val linenArgb = AndroidColor.parseColor("#F6F2EA")
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, linenArgb),
            navigationBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, linenArgb)
        )

        setContent {
            ClaraAtelierTheme {
                ClaraAtelierAppRoot(
                    viewModel = viewModel,
                    requestedTabFlow = requestedTab,
                    onConsumeRequestedTab = { _requestedTab.value = null },
                    onLaunchApkInstaller = { apkFile ->
                        runCatching { startActivity(viewModel.otaManager.createInstallApkIntent(apkFile)) }
                    },
                    onOpenUnknownSourcesSettings = {
                        runCatching { startActivity(viewModel.otaManager.createUnknownSourcesSettingsIntent()) }
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationNavigationIntent(intent)
    }

    private fun handleNotificationNavigationIntent(intent: Intent?) {
        val target = intent?.getStringExtra(EXTRA_OPEN_TAB)?.trim()
        if (!target.isNullOrEmpty()) {
            _requestedTab.value = target
        }
    }

    companion object {
        const val EXTRA_OPEN_TAB = "extra_open_tab"
        const val TAB_BRIEFING = "briefing"
        const val TAB_FINANCES = "finances"
        const val TAB_SETUP = "setup"
    }

    override fun onResume() {
        super.onResume()
        viewModel.onForegroundResume()
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            viewModel.onMemoryPressure()
        }
    }
}

@Composable
private fun ClaraAtelierAppRoot(
    viewModel: SecretaryViewModel,
    requestedTabFlow: StateFlow<String?>,
    onConsumeRequestedTab: () -> Unit,
    onLaunchApkInstaller: (File) -> Unit,
    onOpenUnknownSourcesSettings: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val pendingTab by requestedTabFlow.collectAsState()
    val screenStateHolder = rememberSaveableStateHolder()
    var currentTab by rememberSaveable(
        stateSaver = enumStateSaver(AtelierDestination.entries.toTypedArray(), AtelierDestination.PULSE)
    ) { mutableStateOf(AtelierDestination.PULSE) }
    var requestedLedgerSection by remember { mutableStateOf<LedgerSection?>(null) }
    var showBalanceGapsDialog by rememberSaveable { mutableStateOf(false) }
    var showQuickLogDialog by rememberSaveable { mutableStateOf(false) }

    val availableCategories = remember(uiState.transactions) {
        val counts = uiState.transactions
            .filter { it.category.isNotBlank() }
            .groupingBy { it.category }
            .eachCount()
        val merged = LinkedHashSet<String>()
        merged.addAll(counts.entries.sortedByDescending { it.value }.map { it.key })
        merged.addAll(DayBookParserAndHygiene.SHEET_CATEGORIES)
        merged.filterNot {
            it.equals("Uncategorized", ignoreCase = true) ||
                it.equals("Split", ignoreCase = true)
        }
    }

    LaunchedEffect(pendingTab) {
        when (pendingTab) {
            MainActivity.TAB_BRIEFING -> currentTab = AtelierDestination.PULSE
            MainActivity.TAB_FINANCES -> currentTab = AtelierDestination.LEDGER
            MainActivity.TAB_SETUP -> currentTab = AtelierDestination.STUDIO
            else -> return@LaunchedEffect
        }
        onConsumeRequestedTab()
    }

    val csvPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.importCsvOrTsvFile(uri)
    }

    val modelPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.importLiteRtModelUri(uri)
    }

    val isKeyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val showDock = !(currentTab == AtelierDestination.CLARA && isKeyboardOpen)
    val showQuickLogOrb = currentTab == AtelierDestination.PULSE || currentTab == AtelierDestination.LEDGER

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LinenCanvas)
            .statusBarsPadding()
            .imePadding()
    ) {
        Crossfade(
            targetState = currentTab,
            modifier = Modifier.fillMaxSize(),
            label = "atelier_tab_crossfade"
        ) { dest ->
            screenStateHolder.SaveableStateProvider(dest.name) {
                when (dest) {
                    AtelierDestination.PULSE -> PulseScreen(
                        snapshot = uiState.snapshot,
                        profile = uiState.profile,
                        briefingText = uiState.briefingText,
                        isGeneratingBriefing = uiState.isGeneratingBriefing,
                        forecastReport = uiState.effectiveForecastReport,
                        isGeneratingForecast = uiState.isGeneratingForecast,
                        hasGeminiKey = uiState.hasGeminiKey,
                        isForecastStale = uiState.isForecastStale,
                        isSyncingAll = uiState.isSyncingFinances,
                        availableOtaVersion = uiState.otaState.availableRelease?.versionName,
                        onOpenOtaSetup = { currentTab = AtelierDestination.STUDIO },
                        onGenerateBriefing = { viewModel.generateExecutiveBriefing() },
                        onRefreshForecast = { viewModel.generateGeminiForecast(silent = false) },
                        onRefreshAll = { viewModel.syncAllSources() },
                        onOpenClara = { preset ->
                            currentTab = AtelierDestination.CLARA
                            if (!preset.isNullOrBlank()) viewModel.sendConsultationMessage(preset)
                        },
                        onOpenLedgerOverview = {
                            requestedLedgerSection = LedgerSection.OVERVIEW
                            currentTab = AtelierDestination.LEDGER
                        },
                        onOpenLedgerForecast = {
                            requestedLedgerSection = LedgerSection.FORECAST
                            currentTab = AtelierDestination.LEDGER
                        },
                        onOpenLedgerFeed = {
                            requestedLedgerSection = LedgerSection.TRANSACTIONS
                            currentTab = AtelierDestination.LEDGER
                        },
                        onOpenLedgerSsf = {
                            requestedLedgerSection = LedgerSection.SSF
                            currentTab = AtelierDestination.LEDGER
                        },
                        onOpenBalanceGaps = { showBalanceGapsDialog = true }
                    )

                    AtelierDestination.LEDGER -> LedgerScreen(
                        snapshot = uiState.snapshot,
                        profile = uiState.profile,
                        transactions = uiState.transactions,
                        forecastReport = uiState.effectiveForecastReport,
                        isGeneratingForecast = uiState.isGeneratingForecast,
                        forecastError = uiState.forecastError,
                        hasGeminiKey = uiState.hasGeminiKey,
                        isForecastStale = uiState.isForecastStale,
                        isSyncing = uiState.isSyncingFinances,
                        syncMessage = uiState.syncStatusMessage,
                        statusToast = uiState.statusToast,
                        requestedSection = requestedLedgerSection,
                        onConsumeRequestedSection = { requestedLedgerSection = null },
                        onSyncNow = { viewModel.syncDayBook() },
                        onRefreshForecast = { viewModel.generateGeminiForecast(silent = false) },
                        onOpenQuickLog = { showQuickLogDialog = true },
                        onUpdateTransaction = { txId, desc, cat, splits ->
                            viewModel.updateTransactionDetails(txId, desc, cat, splits)
                        },
                        onMoveAtmToCashWallet = { txId ->
                            viewModel.moveAtmWithdrawalToCashWallet(txId)
                        },
                        onSettleShopCredit = { bankTxId, shopName ->
                            viewModel.settleShopCreditWithBankPayment(bankTxId, shopName)
                        },
                        onTrackIpoHold = { tx, company, holdAmount ->
                            viewModel.trackIpoHold(
                                companyName = company,
                                holdAmount = holdAmount,
                                feeAmount = tx.debit,
                                accountType = tx.accountType,
                                appliedDateIso = tx.dateIso,
                                sourceTxFingerprint = tx.fingerprintKey()
                            )
                        },
                        onResolveIpoHold = { holdId, allotted ->
                            viewModel.resolveIpoHold(holdId, allotted)
                        },
                        onCreateClientDeal = { txId, clientName, partyName, partyPayable, officeShare ->
                            viewModel.createClientDealFromCredit(txId, clientName, partyName, partyPayable, officeShare)
                        },
                        onLinkTxToClientDeal = { txId, dealId, role ->
                            viewModel.linkTransactionToClientDeal(txId, dealId, role)
                        },
                        onSettleClientDeal = { dealId ->
                            viewModel.markClientDealSettled(dealId)
                        },
                        onCalibrateBankBalance = { acctType, targetBalance ->
                            viewModel.calibrateBankBalance(acctType, targetBalance)
                        },
                        onUpdateSsfPlan = { targetMonths, lumpSum, loanRatePct, savingsRatePct ->
                            viewModel.updateSsfPlanPreferences(
                                targetMonths = targetMonths,
                                lumpSum = lumpSum,
                                loanRatePct = loanRatePct,
                                savingsRatePct = savingsRatePct
                            )
                        },
                        onAskClaraAboutDailyExpenses = {
                            currentTab = AtelierDestination.CLARA
                            viewModel.sendConsultationMessage(
                                "Analyze my daily expenses over the last 7 days against my daily budget cap and give me specific suggestions to optimize today's spending."
                            )
                        },
                        onAskClaraAboutForecast = {
                            currentTab = AtelierDestination.CLARA
                            viewModel.sendConsultationMessage(
                                "Walk me through my month-end forecast, Debit Card earnings vs spending trend, 3-to-6 month cash runway, and tell me the top 3 concrete moves I should make right now."
                            )
                        },
                        onAskClaraAboutSsfLoan = {
                            currentTab = AtelierDestination.CLARA
                            viewModel.sendConsultationMessage(
                                "Build a realistic SSF Special Loan payoff plan for me using my current SSF loan balance, FY 2083/84 interest rate, Ashad-end interest deadline, and available cash surplus. Tell me how much to pay monthly and whether I should put a lump sum now."
                            )
                        },
                        onNavigateToStudio = { currentTab = AtelierDestination.STUDIO }
                    )

                    AtelierDestination.CLARA -> ClaraScreen(
                        profile = uiState.profile,
                        messages = uiState.chatMessages,
                        pendingActions = uiState.pendingAdvisorActions,
                        executingActionIds = uiState.executingAdvisorActionIds,
                        streamingReply = uiState.streamingReply,
                        isGenerating = uiState.isGeneratingChat,
                        thinkingStatus = uiState.advisorThinkingStatus,
                        engineStatusLabel = uiState.activeAdvisorStatusLabel,
                        isAiReady = uiState.isAdvisorAiReady,
                        onSendMessage = { viewModel.sendConsultationMessage(it) },
                        onStopGeneration = { viewModel.stopGeneration() },
                        onClearChat = { viewModel.clearChatHistory() },
                        onApproveAction = { viewModel.approvePendingAdvisorAction(it) },
                        onDismissAction = { viewModel.dismissPendingAdvisorAction(it) },
                        onOpenStudio = { currentTab = AtelierDestination.STUDIO }
                    )

                    AtelierDestination.STUDIO -> StudioScreen(
                        profile = uiState.profile,
                        detectedModelFiles = uiState.detectedModels,
                        engineStatusLabel = uiState.activeAdvisorStatusLabel,
                        isModelLoading = uiState.engineState.isLoading,
                        isGemmaLoaded = uiState.engineState.isReady,
                        isTestingGeminiKey = uiState.isTestingGeminiKey,
                        isTestingOpenAiKey = uiState.isTestingOpenAiKey,
                        modelImportProgress = uiState.modelImportProgress,
                        otaState = uiState.otaState,
                        statusToast = uiState.statusToast,
                        onSaveProfile = { viewModel.updateProfile(it) },
                        onSyncDayBook = { viewModel.syncDayBook() },
                        onImportCsvPicker = {
                            csvPickerLauncher.launch(arrayOf("text/*", "application/json", "*/*"))
                        },
                        onPickLiteRtModel = {
                            modelPickerLauncher.launch(arrayOf("*/*"))
                        },
                        onScanModels = { viewModel.scanDeviceForModels() },
                        onSelectModelPath = { viewModel.selectModelPath(it) },
                        onLoadGemma = { viewModel.loadGemmaModel() },
                        onUnloadGemma = { viewModel.unloadGemmaModel() },
                        onTestGeminiConnection = { key, model -> viewModel.testGeminiCloudConnection(key, model) },
                        onTestOpenAiConnection = { url, key, model -> viewModel.testOpenAiCloudConnection(url, key, model) },
                        onCheckForUpdate = { viewModel.checkForOtaUpdate(silent = false) },
                        onDownloadAndInstallUpdate = {
                            viewModel.downloadAndInstallOtaUpdate(
                                onLaunchInstaller = onLaunchApkInstaller,
                                onNeedInstallPermission = onOpenUnknownSourcesSettings
                            )
                        }
                    )
                }
            }
        }

        // Warm linen bottom scrim + Signature Floating Ink Capsule Dock + Companion Cobalt Quick-Log Orb
        AnimatedVisibility(
            visible = showDock,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Transparent,
                                0.34f to LinenCanvas.copy(alpha = 0.92f),
                                1.0f to LinenCanvas
                            )
                        )
                    )
                    .navigationBarsPadding()
                    .padding(start = 18.dp, end = 18.dp, top = 20.dp, bottom = 12.dp)
            ) {
                FloatingAtelierDock(
                    currentTab = currentTab,
                    showQuickLogOrb = showQuickLogOrb,
                    onSelectTab = { currentTab = it },
                    onQuickLog = { showQuickLogDialog = true }
                )
            }
        }
    }

    if (showQuickLogDialog) {
        AddTransactionDialog(
            currency = uiState.profile.currencySymbol,
            hasAppsScript = uiState.profile.appsScriptUrl.startsWith("https://"),
            availableCategories = availableCategories,
            onDismiss = { showQuickLogDialog = false },
            onSubmit = { desc, amt, isDebit, cat, pushRemote, splits, accountType, fundingSource ->
                showQuickLogDialog = false
                viewModel.addManualTransaction(
                    description = desc,
                    amount = amt,
                    isDebit = isDebit,
                    category = cat,
                    pushRemote = pushRemote,
                    splits = splits,
                    accountType = accountType,
                    fundingSource = fundingSource
                )
            }
        )
    }

    if (showBalanceGapsDialog && uiState.snapshot.hygieneReport.balanceAnomalies.isNotEmpty()) {
        BalanceGapDetailsDialog(
            anomalies = uiState.snapshot.hygieneReport.balanceAnomalies,
            currencySymbol = uiState.profile.currencySymbol,
            onDismiss = { showBalanceGapsDialog = false },
            onOpenFinances = {
                requestedLedgerSection = LedgerSection.TRANSACTIONS
                currentTab = AtelierDestination.LEDGER
            },
            onAskAdvisor = {
                currentTab = AtelierDestination.CLARA
                viewModel.sendConsultationMessage(
                    "List all my running-balance gaps with dates, expected vs recorded balances, and tell me which transactions to verify on my bank statement."
                )
            }
        )
    }
}

@Composable
private fun FloatingAtelierDock(
    currentTab: AtelierDestination,
    showQuickLogOrb: Boolean,
    onSelectTab: (AtelierDestination) -> Unit,
    onQuickLog: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = CircleShape,
            color = InkPrimary,
            border = BorderStroke(1.dp, Color(0xFF9EB5FF).copy(alpha = 0.24f)),
            shadowElevation = 12.dp,
            modifier = Modifier.weight(1f)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(InkPrimary, SapphireMid, UltramarineDeep)
                        )
                    )
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AtelierDestination.entries.forEach { dest ->
                    val selected = currentTab == dest
                    val pillColor by animateColorAsState(
                        targetValue = if (selected) PaperOnInk else Color.Transparent,
                        label = "dock_pill"
                    )
                    val contentColor by animateColorAsState(
                        targetValue = if (selected) InkPrimary else MutedOnInk,
                        label = "dock_content"
                    )
                    val interactionSource = remember { MutableInteractionSource() }
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(pillColor)
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                onClick = { onSelectTab(dest) }
                            )
                            .padding(
                                horizontal = if (selected) 14.dp else 12.dp,
                                vertical = 10.dp
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = dest.icon,
                            contentDescription = dest.label,
                            tint = if (selected && dest == AtelierDestination.CLARA) CobaltPrimary else contentColor,
                            modifier = Modifier.size(19.dp)
                        )
                        if (selected) {
                            Text(
                                text = dest.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = contentColor,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = showQuickLogOrb,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Surface(
                onClick = onQuickLog,
                shape = CircleShape,
                color = CobaltPrimary,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                shadowElevation = 12.dp,
                modifier = Modifier.size(54.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(CobaltPrimary, IrisGlow)
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Log transaction",
                        tint = PaperSurface,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}
