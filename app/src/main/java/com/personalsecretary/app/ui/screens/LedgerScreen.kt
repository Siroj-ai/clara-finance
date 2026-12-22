package com.personalsecretary.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.personalsecretary.app.data.AccountType
import com.personalsecretary.app.data.ClientDealRecord
import com.personalsecretary.app.data.DailySpendStatus
import com.personalsecretary.app.data.DayBookParserAndHygiene
import com.personalsecretary.app.data.ExecutiveAnalyticsEngine
import com.personalsecretary.app.data.ExecutiveSnapshot
import com.personalsecretary.app.data.GeminiForecastReport
import com.personalsecretary.app.data.IpoHoldRecord
import com.personalsecretary.app.data.SecretaryProfile
import com.personalsecretary.app.data.SsfLoanPayoffPlan
import com.personalsecretary.app.data.SsfSummary
import com.personalsecretary.app.data.TransactionRecord
import com.personalsecretary.app.data.TransactionSplitItem
import com.personalsecretary.app.data.displayLabel
import com.personalsecretary.app.data.isHighlightedSpendCategory
import com.personalsecretary.app.ui.components.AtelierFilterChip
import com.personalsecretary.app.ui.components.AtelierHairline
import com.personalsecretary.app.ui.components.AtelierJewelSlab
import com.personalsecretary.app.ui.components.AtelierKickerRow
import com.personalsecretary.app.ui.components.AtelierMonthlyCashFlowChart
import com.personalsecretary.app.ui.components.AtelierRunwayBar
import com.personalsecretary.app.ui.components.AtelierSegmentedControl
import com.personalsecretary.app.ui.components.AtelierSheet
import com.personalsecretary.app.ui.components.BalanceGapListSection
import com.personalsecretary.app.ui.components.atelierTextFieldColors
import com.personalsecretary.app.ui.enumStateSaver
import com.personalsecretary.app.ui.theme.CobaltInk
import com.personalsecretary.app.ui.theme.CobaltPrimary
import com.personalsecretary.app.ui.theme.CobaltSoft
import com.personalsecretary.app.ui.theme.HairlineRule
import com.personalsecretary.app.ui.theme.InkElevated
import com.personalsecretary.app.ui.theme.InkMuted
import com.personalsecretary.app.ui.theme.InkPrimary
import com.personalsecretary.app.ui.theme.InkSecondary
import com.personalsecretary.app.ui.theme.IrisAccent
import com.personalsecretary.app.ui.theme.IrisSoft
import com.personalsecretary.app.ui.theme.MutedOnInk
import com.personalsecretary.app.ui.theme.OchreSoft
import com.personalsecretary.app.ui.theme.OchreWarning
import com.personalsecretary.app.ui.theme.OlivePositive
import com.personalsecretary.app.ui.theme.OliveSoft
import com.personalsecretary.app.ui.theme.PaperOnInk
import com.personalsecretary.app.ui.theme.PaperSurface
import com.personalsecretary.app.ui.theme.StoneSurface
import com.personalsecretary.app.ui.theme.StoneSurfaceDeep
import com.personalsecretary.app.ui.theme.TerracottaAlert
import com.personalsecretary.app.ui.theme.TerracottaSoft
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt

enum class LedgerSection(val label: String) {
    OVERVIEW("Overview"),
    FORECAST("Forecast"),
    TRANSACTIONS("Feed"),
    SSF("SSF")
}

@Composable
fun LedgerScreen(
    snapshot: ExecutiveSnapshot,
    profile: SecretaryProfile,
    transactions: List<TransactionRecord>,
    forecastReport: GeminiForecastReport? = null,
    isGeneratingForecast: Boolean = false,
    forecastError: String? = null,
    hasGeminiKey: Boolean = false,
    isForecastStale: Boolean = false,
    isSyncing: Boolean,
    syncMessage: String?,
    statusToast: String?,
    requestedSection: LedgerSection? = null,
    onConsumeRequestedSection: () -> Unit = {},
    onSyncNow: () -> Unit,
    onRefreshForecast: () -> Unit = {},
    onOpenQuickLog: () -> Unit,
    onUpdateTransaction: (txId: String, description: String, category: String, splits: List<TransactionSplitItem>) -> Unit,
    onMoveAtmToCashWallet: (txId: String) -> Unit = {},
    onSettleShopCredit: (bankTxId: String, shopName: String?) -> Unit = { _, _ -> },
    onTrackIpoHold: (tx: TransactionRecord, company: String, holdAmount: Double) -> Unit = { _, _, _ -> },
    onResolveIpoHold: (holdId: String, allotted: Boolean) -> Unit = { _, _ -> },
    onCreateClientDeal: (txId: String, clientName: String, partyName: String, expectedPartyPayable: Double, expectedOfficeShare: Double) -> Unit = { _, _, _, _, _ -> },
    onLinkTxToClientDeal: (txId: String, dealId: String, role: String) -> Unit = { _, _, _ -> },
    onSettleClientDeal: (dealId: String) -> Unit = {},
    onCalibrateBankBalance: (accountType: AccountType, targetBalance: Double) -> Unit = { _, _ -> },
    onUpdateSsfPlan: (targetMonths: Int, lumpSum: Double, loanRatePct: Double, savingsRatePct: Double) -> Unit,
    onAskClaraAboutDailyExpenses: () -> Unit,
    onAskClaraAboutForecast: () -> Unit = {},
    onAskClaraAboutSsfLoan: () -> Unit,
    onNavigateToStudio: () -> Unit
) {
    val cur = profile.currencySymbol
    var activeSection by rememberSaveable(
        stateSaver = enumStateSaver(LedgerSection.entries.toTypedArray(), LedgerSection.OVERVIEW)
    ) { mutableStateOf(LedgerSection.OVERVIEW) }
    var searchQuery by remember { mutableStateOf("") }
    var filterMode by remember { mutableStateOf("ALL") } // ALL, UNCAT, DEBIT, CREDIT, ANOMALY
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var showAllTimeCategories by remember { mutableStateOf(false) }
    var showBalanceGapsExpanded by rememberSaveable { mutableStateOf(false) }
    var editingTx by remember { mutableStateOf<TransactionRecord?>(null) }
    var calibratingAccount by remember { mutableStateOf<AccountType?>(null) }

    LaunchedEffect(requestedSection) {
        if (requestedSection != null) {
            activeSection = requestedSection
            onConsumeRequestedSection()
        }
    }

    val categoryCounts = remember(transactions) {
        transactions
            .filter { it.category.isNotBlank() }
            .groupingBy { it.category }
            .eachCount()
    }
    val sheetCategories = remember(categoryCounts) {
        val fromSheet = categoryCounts.entries
            .sortedByDescending { it.value }
            .map { it.key }
        val merged = LinkedHashSet<String>()
        merged.addAll(fromSheet)
        merged.addAll(DayBookParserAndHygiene.SHEET_CATEGORIES)
        merged.filterNot {
            it.equals("Uncategorized", ignoreCase = true) ||
                it.equals("Split", ignoreCase = true)
        }
    }

    val sortedTransactions = remember(transactions) {
        transactions
            .withIndex()
            .sortedWith(
                compareByDescending<IndexedValue<TransactionRecord>> { it.value.dateIso }
                    .thenByDescending { it.index }
            )
            .map { it.value }
    }

    val filteredTxns = remember(sortedTransactions, searchQuery, filterMode, selectedCategory) {
        sortedTransactions
            .filter { tx ->
                val matchesMode = when (filterMode) {
                    "UNCAT" -> tx.category.equals("Uncategorized", ignoreCase = true) ||
                        tx.category.equals("Other", ignoreCase = true)
                    "DEBIT" -> tx.debit > 0.0
                    "CREDIT" -> tx.credit > 0.0
                    "NABIL" -> tx.accountType == AccountType.DEBIT
                    "SBL" -> tx.accountType == AccountType.SIDDHARTHA
                    "MYRA" -> tx.accountType == AccountType.MYRA_NABIL
                    "CASH" -> tx.accountType == AccountType.CASH_WALLET
                    "KHATA" -> tx.accountType == AccountType.SHOP_CREDIT
                    "DEALS" -> tx.isClientPassThrough || DayBookParserAndHygiene.isNamasteOrPartyPayment(tx)
                    "POCKET" -> tx.accountType == AccountType.WIFE_CASH || tx.accountType == AccountType.OTHER_BANK
                    "ANOMALY" -> tx.isBalanceAnomaly
                    else -> true
                }
                val matchesCat = selectedCategory == null || tx.matchesCategory(selectedCategory!!)
                val q = searchQuery.trim()
                val matchesSearch = q.isEmpty() ||
                    tx.normalizedDescription.contains(q, ignoreCase = true) ||
                    tx.description.contains(q, ignoreCase = true) ||
                    tx.category.contains(q, ignoreCase = true) ||
                    tx.fundingSource.contains(q, ignoreCase = true) ||
                    tx.dateIso.contains(q, ignoreCase = true) ||
                    tx.splits.any { s ->
                        s.label.contains(q, ignoreCase = true) || s.category.contains(q, ignoreCase = true)
                    }
                matchesMode && matchesCat && matchesSearch
            }
            .take(150)
    }

    val groupedByDate = remember(filteredTxns) {
        filteredTxns.groupBy { it.dateIso.ifBlank { "Undated" } }.entries.toList()
    }

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = navBottom + 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Editorial Masthead
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "FINANCIAL STATEMENT",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkMuted
                    )
                    Text(
                        text = "Ledger",
                        style = MaterialTheme.typography.displayMedium,
                        color = InkPrimary
                    )
                    Text(
                        text = snapshot.hygieneReport.lastSyncedLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    onClick = onSyncNow,
                    enabled = !isSyncing,
                    shape = CircleShape,
                    color = PaperSurface,
                    border = BorderStroke(1.dp, HairlineRule),
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (isSyncing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = CobaltPrimary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Sync Day Book",
                                tint = InkPrimary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }
        }

        if (!syncMessage.isNullOrBlank()) {
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = CobaltSoft,
                    border = BorderStroke(1.dp, CobaltPrimary.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = syncMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = CobaltInk,
                            modifier = Modifier.weight(1f)
                        )
                        if (profile.appsScriptUrl.isBlank()) {
                            TextButton(onClick = onNavigateToStudio) {
                                Text("Studio", color = CobaltInk, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }

        if (!statusToast.isNullOrBlank()) {
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = StoneSurface,
                    border = BorderStroke(1.dp, HairlineRule),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = statusToast,
                        style = MaterialTheme.typography.bodySmall,
                        color = InkPrimary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }
        }

        // 2. Swiss Ruled 2x2 Balance Matrix (Guaranteed Equal Height, Zero Card Clutter)
        item {
            AtelierSheet(contentPadding = PaddingValues(0.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max)
                ) {
                    BalanceMatrixCell(
                        kicker = if (snapshot.siddharthaBalance != 0.0 || snapshot.myraNabilBalance != 0.0) "CUMULATIVE LIQUID · TAP SBL" else "DEBIT LIQUID",
                        value = ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.cumulativeLiquidBalance),
                        sub = if (snapshot.siddharthaBalance != 0.0 || snapshot.myraNabilBalance != 0.0) {
                            "Nabil ${compactAmountLabel(snapshot.debitBalance)} · SBL ${compactAmountLabel(snapshot.siddharthaBalance)} · Myra ${compactAmountLabel(snapshot.myraNabilBalance)}"
                        } else {
                            "${snapshot.hygieneReport.uniqueDebitRows} clean rows"
                        },
                        valueColor = OlivePositive,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable { calibratingAccount = AccountType.SIDDHARTHA }
                    )
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(HairlineRule)
                    )
                    BalanceMatrixCell(
                        kicker = "CREDIT CARD",
                        value = ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.creditCardBalance),
                        sub = "Outstanding balance",
                        valueColor = if (snapshot.creditCardBalance < 0.0) TerracottaAlert else InkPrimary,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
                AtelierHairline()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max)
                ) {
                    BalanceMatrixCell(
                        kicker = "SSF NET EQUITY",
                        value = ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.ssfSummary.netEquity),
                        sub = "Saved ${compactAmountLabel(snapshot.ssfSummary.refundableAmount)} · Loan ${compactAmountLabel(snapshot.ssfSummary.totalDueAmount)}",
                        valueColor = CobaltInk,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable { activeSection = LedgerSection.SSF }
                    )
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(HairlineRule)
                    )
                    BalanceMatrixCell(
                        kicker = "SIDE EARNINGS",
                        value = ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.earningsTotal + snapshot.clientNetMarginTotal),
                        sub = if (snapshot.clientNetMarginTotal != 0.0) {
                            "Sheet + ${compactAmountLabel(snapshot.clientNetMarginTotal)} deal margin"
                        } else {
                            snapshot.earningsMonthLabel.ifBlank { "Earnings vs Salary" }
                        },
                        valueColor = InkPrimary,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
            }
        }

        // 3. Compact Hygiene Ribbon (only when flagged)
        if (snapshot.hygieneReport.duplicatesRemoved > 0 ||
            snapshot.hygieneReport.balanceAnomalies.isNotEmpty() ||
            snapshot.hygieneReport.ssfRefErrorFixedLocally
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = OchreSoft,
                    border = BorderStroke(1.dp, OchreWarning.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = OchreWarning, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Day Book Hygiene Shield",
                                style = MaterialTheme.typography.titleSmall,
                                color = InkPrimary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Text(
                            text = buildString {
                                if (snapshot.hygieneReport.duplicatesRemoved > 0) {
                                    append("• Filtered ${snapshot.hygieneReport.duplicatesRemoved} duplicate rows (${snapshot.hygieneReport.rawDebitRows} → ${snapshot.hygieneReport.uniqueDebitRows}).\n")
                                }
                                if (snapshot.hygieneReport.autoCategorizedCount > 0) {
                                    append("• Auto-categorized ${snapshot.hygieneReport.autoCategorizedCount} blank rows locally.\n")
                                }
                                if (snapshot.hygieneReport.balanceAnomalies.isNotEmpty()) {
                                    append("• Flagged ${snapshot.hygieneReport.balanceAnomalies.size} running-balance gaps.\n")
                                }
                                if (snapshot.hygieneReport.ssfRefErrorFixedLocally) {
                                    append("• Fixed SSF K3 #REF! locally using Refundable − Total Due.")
                                }
                            }.trim(),
                            style = MaterialTheme.typography.bodySmall,
                            color = InkSecondary
                        )
                        if (snapshot.hygieneReport.balanceAnomalies.isNotEmpty()) {
                            val gapCount = snapshot.hygieneReport.balanceAnomalies.size
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    onClick = { showBalanceGapsExpanded = !showBalanceGapsExpanded },
                                    shape = RoundedCornerShape(9.dp),
                                    color = PaperSurface,
                                    border = BorderStroke(1.dp, OchreWarning.copy(alpha = 0.4f)),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (showBalanceGapsExpanded) "Hide Gaps" else "Inspect $gapCount Gap${if (gapCount == 1) "" else "s"}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = InkPrimary,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Icon(
                                            imageVector = if (showBalanceGapsExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = null,
                                            tint = InkPrimary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                Surface(
                                    onClick = {
                                        filterMode = "ANOMALY"
                                        activeSection = LedgerSection.TRANSACTIONS
                                    },
                                    shape = RoundedCornerShape(9.dp),
                                    color = InkPrimary
                                ) {
                                    Text(
                                        text = "Filter Feed",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = PaperOnInk,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                            }
                            if (showBalanceGapsExpanded) {
                                BalanceGapListSection(
                                    anomalies = snapshot.hygieneReport.balanceAnomalies,
                                    currencySymbol = cur
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Recessed Segmented Section Switcher
        item {
            AtelierSegmentedControl(
                options = LedgerSection.entries.map { it to it.label },
                selected = activeSection,
                onSelect = { activeSection = it }
            )
        }

        when (activeSection) {
            LedgerSection.OVERVIEW -> {
                if (snapshot.activeIpoHolds.isNotEmpty() || snapshot.clientDeals.isNotEmpty()) {
                    item {
                        IpoAndClientDealsCard(
                            activeIpoHolds = snapshot.activeIpoHolds,
                            allottedTotal = snapshot.ipoAllottedPortfolioTotal,
                            clientDeals = snapshot.clientDeals,
                            currency = cur,
                            onResolveIpoHold = onResolveIpoHold,
                            onSettleClientDeal = onSettleClientDeal
                        )
                    }
                }
                // Daily Velocity & Coach
                if (snapshot.dailyExpenses14d.isNotEmpty()) {
                    item {
                        DailyVelocityAtelierCard(
                            snapshot = snapshot,
                            currency = cur,
                            onTapTransaction = { editingTx = it },
                            onLogExpense = onOpenQuickLog,
                            onAskClaraAboutDailyExpenses = onAskClaraAboutDailyExpenses
                        )
                    }
                }

                // Monthly Cash Flow
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AtelierKickerRow(kicker = "CASH FLOW // MONTHLY INFLOW VS OUTFLOW")
                        AtelierSheet {
                            AtelierMonthlyCashFlowChart(flows = snapshot.monthlyCashFlows)
                        }
                    }
                }

                // Category Envelopes (Tap to drill down into Transactions!)
                val activeCategories = if (showAllTimeCategories) snapshot.allTimeCategories else snapshot.topCategories30d
                if (activeCategories.isNotEmpty() || snapshot.allTimeCategories.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            AtelierKickerRow(
                                kicker = if (showAllTimeCategories) "ENVELOPES // ALL TIME" else "ENVELOPES // 30-DAY BURN ${ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.dailyBurnRate30d)}/D",
                                trailing = {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        AtelierFilterChip(
                                            selected = !showAllTimeCategories,
                                            label = "30d",
                                            onClick = { showAllTimeCategories = false }
                                        )
                                        AtelierFilterChip(
                                            selected = showAllTimeCategories,
                                            label = "All",
                                            onClick = { showAllTimeCategories = true }
                                        )
                                    }
                                }
                            )
                            AtelierSheet(contentPadding = PaddingValues(0.dp)) {
                                activeCategories.forEachIndexed { idx, cat ->
                                    val highlighted = isHighlightedSpendCategory(cat.category)
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                selectedCategory = cat.category
                                                filterMode = "ALL"
                                                activeSection = LedgerSection.TRANSACTIONS
                                            }
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "${cat.category} (${cat.count})",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = InkPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .padding(end = 8.dp)
                                            )
                                            Text(
                                                text = "${ExecutiveAnalyticsEngine.formatMoney(cur, cat.amount)}  ·  ${cat.sharePercent}%",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = if (highlighted) TerracottaAlert else InkPrimary
                                            )
                                        }
                                        AtelierRunwayBar(
                                            progress = (cat.sharePercent / 100.0).toFloat().coerceIn(0f, 1f),
                                            fillColor = if (highlighted) TerracottaAlert else CobaltPrimary,
                                            trackColor = StoneSurface,
                                            height = 5.dp
                                        )
                                    }
                                    if (idx < activeCategories.lastIndex) {
                                        AtelierHairline(modifier = Modifier.padding(horizontal = 16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            LedgerSection.FORECAST -> {
                item {
                    LedgerForecastSection(
                        snapshot = snapshot,
                        profile = profile,
                        forecast = snapshot.forecast,
                        report = forecastReport,
                        isGeneratingForecast = isGeneratingForecast,
                        forecastError = forecastError,
                        hasGeminiKey = hasGeminiKey,
                        isForecastStale = isForecastStale,
                        onRefreshForecast = onRefreshForecast,
                        onNavigateToStudio = onNavigateToStudio,
                        onAskClaraAboutForecast = onAskClaraAboutForecast
                    )
                }
            }

            LedgerSection.TRANSACTIONS -> {
                // Search + Type + Category Filters
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        AtelierKickerRow(
                            kicker = "CHRONOLOGICAL FEED // ${filteredTxns.size} OF ${transactions.size}",
                            trailing = if (selectedCategory != null || filterMode != "ALL" || searchQuery.isNotBlank()) {
                                {
                                    Text(
                                        text = "Reset",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = CobaltInk,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.clickable {
                                            selectedCategory = null
                                            filterMode = "ALL"
                                            searchQuery = ""
                                        }
                                    )
                                }
                            } else null
                        )
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search merchant, category, or YYYY-MM-DD") },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = InkMuted) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = atelierTextFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                "ALL" to "All",
                                "NABIL" to "Nabil",
                                "SBL" to "Siddhartha",
                                "MYRA" to "Myra",
                                "CASH" to "Cash Wallet",
                                "KHATA" to "Shop Khata",
                                "DEALS" to "Client Deals",
                                "DEBIT" to "Debits",
                                "CREDIT" to "Credits",
                                "POCKET" to "Wife / Other",
                                "UNCAT" to "Uncat.",
                                "ANOMALY" to "Gaps"
                            ).forEach { (key, label) ->
                                AtelierFilterChip(
                                    selected = filterMode == key,
                                    label = label,
                                    onClick = { filterMode = key }
                                )
                            }
                        }
                        if (sheetCategories.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                AtelierFilterChip(
                                    selected = selectedCategory == null,
                                    label = "All Categories",
                                    selectedContainerColor = CobaltPrimary,
                                    selectedLabelColor = PaperSurface,
                                    onClick = { selectedCategory = null }
                                )
                                sheetCategories.forEach { cat ->
                                    val cnt = categoryCounts[cat] ?: 0
                                    AtelierFilterChip(
                                        selected = selectedCategory.equals(cat, ignoreCase = true),
                                        label = if (cnt > 0) "$cat ($cnt)" else cat,
                                        selectedContainerColor = CobaltPrimary,
                                        selectedLabelColor = PaperSurface,
                                        onClick = {
                                            selectedCategory = if (selectedCategory.equals(cat, ignoreCase = true)) null else cat
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                if (groupedByDate.isEmpty()) {
                    item {
                        AtelierSheet {
                            Text(
                                text = if (transactions.isEmpty()) {
                                    "No transactions loaded yet. Connect your Day Book Apps Script URL or import CSV/JSON in Studio."
                                } else {
                                    "No transactions match your current filter."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = InkMuted
                            )
                        }
                    }
                } else {
                    items(groupedByDate, key = { it.key }) { (dateIso, dayTxns) ->
                        val daySpendTotal = dayTxns
                            .filterNot { DayBookParserAndHygiene.isNonConsumptionTransfer(it) }
                            .sumOf { it.debit }
                        val dayNonConsumptionTotal = dayTxns
                            .filter { DayBookParserAndHygiene.isNonConsumptionTransfer(it) }
                            .sumOf { it.debit }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = formatEditorialDateHeader(dateIso),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = InkMuted,
                                    fontWeight = FontWeight.Bold
                                )
                                if (daySpendTotal > 0.0) {
                                    Text(
                                        text = "-${ExecutiveAnalyticsEngine.formatMoney(cur, daySpendTotal)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = TerracottaAlert,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                } else if (dayNonConsumptionTotal > 0.0) {
                                    Text(
                                        text = "Transfer / IPO ${ExecutiveAnalyticsEngine.formatWholeMoney(cur, dayNonConsumptionTotal)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = InkMuted,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                            AtelierSheet(contentPadding = PaddingValues(0.dp)) {
                                dayTxns.forEachIndexed { idx, tx ->
                                    EditorialTransactionRow(
                                        tx = tx,
                                        currency = cur,
                                        onClick = { editingTx = tx }
                                    )
                                    if (idx < dayTxns.lastIndex) {
                                        AtelierHairline(modifier = Modifier.padding(horizontal = 16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            LedgerSection.SSF -> {
                if (snapshot.ssfSummary.refundableAmount > 0.0 || snapshot.ssfSummary.totalDueAmount > 0.0) {
                    item {
                        SsfVaultAtelierSection(
                            ssf = snapshot.ssfSummary,
                            plan = snapshot.ssfPayoffPlan,
                            currency = cur,
                            assistantName = profile.secretaryName,
                            onUpdateSsfPlan = onUpdateSsfPlan,
                            onAskClaraAboutSsfLoan = onAskClaraAboutSsfLoan
                        )
                    }
                } else {
                    item {
                        AtelierSheet {
                            Text(
                                text = "Social Security Fund (SSF)",
                                style = MaterialTheme.typography.titleLarge,
                                color = InkPrimary
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "No SSF rows synced yet. Connect your Day Book sheet with the Social Security Fund tab in Studio to unlock equity tracking and Special Loan payoff planning.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = InkSecondary
                            )
                        }
                    }
                }
            }
        }
    }

    editingTx?.let { target ->
        ClarifyTransactionDialog(
            tx = target,
            currency = cur,
            hasAppsScript = profile.appsScriptUrl.startsWith("https://"),
            availableCategories = sheetCategories,
            unpaidShopCreditByShop = snapshot.unpaidShopCreditByShop,
            activeIpoHolds = snapshot.activeIpoHolds,
            clientDeals = snapshot.clientDeals,
            onMoveAtmToCashWallet = {
                editingTx = null
                onMoveAtmToCashWallet(target.id)
            },
            onSettleShopCredit = { shopName ->
                editingTx = null
                onSettleShopCredit(target.id, shopName)
            },
            onTrackIpoHold = { company, holdAmt ->
                editingTx = null
                onTrackIpoHold(target, company, holdAmt)
            },
            onResolveIpoHold = { holdId, allotted ->
                editingTx = null
                onResolveIpoHold(holdId, allotted)
            },
            onCreateClientDeal = { clientName, partyName, partyPayable, officeShare ->
                editingTx = null
                onCreateClientDeal(target.id, clientName, partyName, partyPayable, officeShare)
            },
            onLinkToClientDeal = { dealId, role ->
                editingTx = null
                onLinkTxToClientDeal(target.id, dealId, role)
            },
            onDismiss = { editingTx = null },
            onSave = { newDesc, newCat, splits ->
                editingTx = null
                onUpdateTransaction(target.id, newDesc, newCat, splits)
            }
        )
    }

    calibratingAccount?.let { targetAcct ->
        CalibrateBankBalanceDialog(
            accountLabel = targetAcct.displayLabel(),
            currentBalance = when (targetAcct) {
                AccountType.SIDDHARTHA -> snapshot.siddharthaBalance
                AccountType.MYRA_NABIL -> snapshot.myraNabilBalance
                else -> snapshot.debitBalance
            },
            currency = cur,
            onDismiss = { calibratingAccount = null },
            onConfirm = { newBal ->
                calibratingAccount = null
                onCalibrateBankBalance(targetAcct, newBal)
            }
        )
    }
}

@Composable
private fun IpoAndClientDealsCard(
    activeIpoHolds: List<IpoHoldRecord>,
    allottedTotal: Double,
    clientDeals: List<ClientDealRecord>,
    currency: String,
    onResolveIpoHold: (holdId: String, allotted: Boolean) -> Unit,
    onSettleClientDeal: (dealId: String) -> Unit
) {
    AtelierSheet(containerColor = PaperSurface, contentPadding = PaddingValues(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (activeIpoHolds.isNotEmpty()) {
                Text(
                    text = "ACTIVE IPO / C-ASBA HOLDS (${activeIpoHolds.size})",
                    style = MaterialTheme.typography.labelSmall,
                    color = CobaltInk,
                    fontWeight = FontWeight.Bold
                )
                activeIpoHolds.forEach { hold ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = CobaltSoft,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = hold.companyName,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = InkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${hold.appliedDateIso} · ${hold.accountType.displayLabel()} · Held in Net Worth",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = InkSecondary
                                    )
                                }
                                Text(
                                    text = ExecutiveAnalyticsEngine.formatWholeMoney(currency, hold.holdAmount),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = CobaltInk,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { onResolveIpoHold(hold.id, true) },
                                    shape = RoundedCornerShape(8.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = OlivePositive, contentColor = PaperSurface),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                                    modifier = Modifier.weight(1f)
                                ) { Text("Allotted", maxLines = 1) }
                                Button(
                                    onClick = { onResolveIpoHold(hold.id, false) },
                                    shape = RoundedCornerShape(8.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = StoneSurface, contentColor = InkPrimary),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                                    modifier = Modifier.weight(1f)
                                ) { Text("Not Allotted", maxLines = 1) }
                            }
                        }
                    }
                }
                if (allottedTotal > 0.0) {
                    Text(
                        text = "Allotted IPO Shares Portfolio: ${ExecutiveAnalyticsEngine.formatWholeMoney(currency, allottedTotal)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = OlivePositive,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (activeIpoHolds.isNotEmpty() && clientDeals.isNotEmpty()) {
                AtelierHairline()
            }

            if (clientDeals.isNotEmpty()) {
                Text(
                    text = "CLIENT DEALS (NAMASTE TRAVEL PASS-THROUGH)",
                    style = MaterialTheme.typography.labelSmall,
                    color = IrisAccent,
                    fontWeight = FontWeight.Bold
                )
                clientDeals.take(5).forEach { deal ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (deal.isOpen) IrisSoft else StoneSurface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = deal.clientName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = InkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "Margin ${ExecutiveAnalyticsEngine.formatWholeMoney(currency, deal.realizedNetMargin)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (deal.realizedNetMargin >= 0.0) OlivePositive else TerracottaAlert,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = "In ${ExecutiveAnalyticsEngine.formatWholeMoney(currency, deal.clientReceived)} · Paid ${ExecutiveAnalyticsEngine.formatWholeMoney(currency, deal.totalActualRemittance)} · Escrow Due ${ExecutiveAnalyticsEngine.formatWholeMoney(currency, deal.payableRemaining)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkSecondary
                            )
                            if (deal.isOpen) {
                                TextButton(
                                    onClick = { onSettleClientDeal(deal.id) },
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                                ) {
                                    Text("Mark Deal Settled", color = IrisAccent, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalibrateBankBalanceDialog(
    accountLabel: String,
    currentBalance: Double,
    currency: String,
    onDismiss: () -> Unit,
    onConfirm: (Double) -> Unit
) {
    var balText by remember(currentBalance) {
        mutableStateOf(if (currentBalance != 0.0) String.format(Locale.US, "%.2f", currentBalance) else "")
    }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PaperSurface,
        shape = RoundedCornerShape(18.dp),
        title = { Text("Calibrate $accountLabel", style = MaterialTheme.typography.titleLarge, color = InkPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Enter your exact current balance from $accountLabel mobile banking. Clara writes a clean Balance Anchor row to Google Sheets so future email alerts track to the paisa.",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary
                )
                OutlinedTextField(
                    value = balText,
                    onValueChange = { balText = it },
                    label = { Text("Exact Current Balance ($currency)") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = atelierTextFieldColors(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsed = balText.trim().replace(",", "").toDoubleOrNull()
                    if (parsed != null && parsed.isFinite()) onConfirm(parsed)
                },
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = CobaltPrimary, contentColor = PaperSurface)
            ) { Text("Anchor Balance") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = InkSecondary) }
        }
    )
}

@Composable
private fun BalanceMatrixCell(
    kicker: String,
    value: String,
    sub: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = kicker,
            style = MaterialTheme.typography.labelSmall,
            color = InkMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = valueColor,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = sub,
            style = MaterialTheme.typography.bodySmall,
            color = InkSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun EditorialTransactionRow(
    tx: TransactionRecord,
    currency: String,
    onClick: () -> Unit
) {
    val isDebit = tx.debit > 0.0
    val isUncat = tx.category.equals("Uncategorized", ignoreCase = true)
    val amountText = if (isDebit) {
        "-${ExecutiveAnalyticsEngine.formatMoney(currency, tx.debit)}"
    } else {
        "+${ExecutiveAnalyticsEngine.formatMoney(currency, tx.credit)}"
    }
    val amountColor = if (isDebit) TerracottaAlert else OlivePositive

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = tx.normalizedDescription.ifBlank { "(No description)" },
                    style = MaterialTheme.typography.titleSmall,
                    color = InkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                val sourceBadge: Pair<String, Pair<Color, Color>>? = when {
                    tx.isClientPassThrough -> "Client Deal" to (IrisSoft to IrisAccent)
                    tx.accountType == AccountType.SIDDHARTHA -> "Siddhartha" to (CobaltSoft to CobaltInk)
                    tx.accountType == AccountType.MYRA_NABIL -> "Myra · Nabil" to (IrisSoft to IrisAccent)
                    tx.accountType == AccountType.WIFE_CASH -> "Cash · Wife" to (IrisSoft to IrisAccent)
                    tx.accountType == AccountType.CASH_WALLET -> "Cash Wallet" to (OliveSoft to OlivePositive)
                    tx.accountType == AccountType.SHOP_CREDIT && tx.isUnpaidShopCredit ->
                        "Khata · ${tx.fundingSource.ifBlank { "Shop" }}" to (OchreSoft to OchreWarning)
                    tx.accountType == AccountType.SHOP_CREDIT ->
                        "Khata · Settled" to (OliveSoft to OlivePositive)
                    tx.accountType == AccountType.OTHER_BANK -> tx.accountType.displayLabel(tx.fundingSource) to (CobaltSoft to CobaltInk)
                    DayBookParserAndHygiene.isIpoCasbaFee(tx) -> "IPO C-ASBA" to (CobaltSoft to CobaltInk)
                    DayBookParserAndHygiene.isSelfTransfer(tx) -> "Self Transfer" to (StoneSurface to InkMuted)
                    else -> null
                }
                if (sourceBadge != null) {
                    Surface(
                        shape = CircleShape,
                        color = sourceBadge.second.first
                    ) {
                        Text(
                            text = sourceBadge.first,
                            style = MaterialTheme.typography.labelSmall,
                            color = sourceBadge.second.second,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            Text(
                text = buildString {
                    append(if (tx.hasSplits) "Split (${tx.splits.size} items)" else tx.category)
                    if (isUncat && !tx.hasSplits) append(" · Tap to label")
                    else if (DayBookParserAndHygiene.isAtmWithdrawal(tx) && tx.settledByTxId != DayBookParserAndHygiene.FLAG_MOVED_TO_CASH_WALLET) {
                        append(" · Tap for Cash Wallet")
                    } else if (tx.autoCategorized && !tx.hasSplits) append(" · auto")
                    if (tx.accountType == AccountType.CREDIT) append(" · CC")
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (tx.hasSplits || isUncat) CobaltInk else InkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (tx.hasSplits) {
                val breakdownSummary = tx.splits.joinToString(" · ") { part ->
                    "${part.label.ifBlank { part.category }} ${ExecutiveAnalyticsEngine.formatMoney(currency, part.amount)}"
                }
                Text(
                    text = breakdownSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (tx.isBalanceAnomaly) {
                Text(
                    text = "Balance gap: ${ExecutiveAnalyticsEngine.formatSignedMoney(currency, tx.balanceDiff)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = TerracottaAlert,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = amountText,
                style = MaterialTheme.typography.titleSmall,
                color = amountColor,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = when {
                    tx.accountType == AccountType.WIFE_CASH -> "Off-bank cash"
                    tx.accountType == AccountType.SHOP_CREDIT && tx.isUnpaidShopCredit -> "Unpaid khata"
                    tx.accountType == AccountType.SHOP_CREDIT -> "Settled"
                    tx.accountType == AccountType.SIDDHARTHA && tx.balance == 0.0 -> "Pre-anchor alert"
                    else -> "Bal ${ExecutiveAnalyticsEngine.formatMoney(currency, tx.balance)}"
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (tx.isUnpaidShopCredit) OchreWarning else InkMuted
            )
        }
    }
}

@Composable
private fun DailyVelocityAtelierCard(
    snapshot: ExecutiveSnapshot,
    currency: String,
    onTapTransaction: (TransactionRecord) -> Unit,
    onLogExpense: () -> Unit,
    onAskClaraAboutDailyExpenses: () -> Unit
) {
    val all14 = snapshot.dailyExpenses14d
    if (all14.isEmpty()) return

    val defaultDateIso = remember(all14) {
        val todayRec = all14.lastOrNull()
        if (todayRec != null && todayRec.totalSpend > 0.0) {
            todayRec.dateIso
        } else {
            all14.lastOrNull { it.totalSpend > 0.0 }?.dateIso ?: todayRec?.dateIso.orEmpty()
        }
    }
    var selectedDateIso by remember(defaultDateIso) { mutableStateOf(defaultDateIso) }
    val selectedDay = all14.firstOrNull { it.dateIso == selectedDateIso } ?: all14.last()
    val last7 = all14.takeLast(7)
    val dailyCap = snapshot.dailyBudgetAllowance

    val statusColor = when (selectedDay.status) {
        DailySpendStatus.NO_SPEND, DailySpendStatus.UNDER_BUDGET -> OlivePositive
        DailySpendStatus.WATCH -> OchreWarning
        DailySpendStatus.OVER_BUDGET -> TerracottaAlert
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AtelierKickerRow(
            kicker = "DAILY VELOCITY // CAP $currency ${String.format(Locale.US, "%,.0f", dailyCap)} · 7D AVG ${compactAmountLabel(snapshot.avgDailySpend7d)}",
            trailing = {
                Surface(
                    onClick = onLogExpense,
                    shape = CircleShape,
                    color = InkPrimary
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = PaperOnInk, modifier = Modifier.size(14.dp))
                        Text("Log", style = MaterialTheme.typography.labelMedium, color = PaperOnInk, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        )
        AtelierSheet {
            // 7-day architectural column chart with dashed daily cap line
            val chartMaxSqrt = remember(last7, dailyCap) {
                val peak = last7.maxOfOrNull { it.totalSpend } ?: 0.0
                sqrt(maxOf(peak, dailyCap * 1.25, 100.0))
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(132.dp)
            ) {
                if (dailyCap > 0.0) {
                    val capRatio = (sqrt(dailyCap) / chartMaxSqrt).toFloat().coerceIn(0.10f, 0.90f)
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 20.dp, bottom = 26.dp)
                            .fillMaxHeight()
                    ) {
                        val y = size.height * (1f - capRatio)
                        drawLine(
                            color = OchreWarning.copy(alpha = 0.7f),
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 2f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(9f, 7f), 0f)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    last7.forEach { day ->
                        val isSelected = day.dateIso == selectedDay.dateIso
                        val barColor = when (day.status) {
                            DailySpendStatus.NO_SPEND -> StoneSurfaceDeep
                            DailySpendStatus.UNDER_BUDGET -> OlivePositive
                            DailySpendStatus.WATCH -> OchreWarning
                            DailySpendStatus.OVER_BUDGET -> TerracottaAlert
                        }
                        val fraction = if (day.totalSpend <= 0.0) {
                            0.06f
                        } else {
                            (sqrt(day.totalSpend) / chartMaxSqrt).toFloat().coerceIn(0.10f, 1f)
                        }
                        Surface(
                            onClick = { selectedDateIso = day.dateIso },
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSelected) CobaltSoft else Color.Transparent,
                            border = if (isSelected) BorderStroke(1.dp, CobaltPrimary.copy(alpha = 0.55f)) else null,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 2.dp, vertical = 5.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Bottom
                            ) {
                                Text(
                                    text = compactAmountLabel(day.totalSpend),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isSelected) CobaltInk else InkMuted,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1,
                                    softWrap = false,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(4.dp))
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                    contentAlignment = Alignment.BottomCenter
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(0.54f)
                                            .fillMaxHeight(fraction)
                                            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                            .background(barColor)
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = day.dayShortLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isSelected) CobaltInk else InkMuted,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // 14-day quick selector strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                all14.reversed().forEach { day ->
                    val chipLabel = when (day.dayShortLabel) {
                        "Today" -> "Today"
                        "Yest" -> "Yest"
                        else -> day.dateIso.takeLast(5)
                    }
                    AtelierFilterChip(
                        selected = day.dateIso == selectedDay.dateIso,
                        label = if (day.totalSpend > 0.0) "$chipLabel · ${compactAmountLabel(day.totalSpend)}" else chipLabel,
                        onClick = { selectedDateIso = day.dateIso }
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // Selected Day Receipt Slip
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = StoneSurface.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, HairlineRule),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(13.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "${selectedDay.dateIso} (${selectedDay.dayShortLabel})",
                                style = MaterialTheme.typography.titleSmall,
                                color = InkPrimary
                            )
                            Text(
                                text = "${selectedDay.status.label} · ${selectedDay.txCount} expense${if (selectedDay.txCount == 1) "" else "s"}" +
                                    if (selectedDay.totalIncome > 0.0) " · +${ExecutiveAnalyticsEngine.formatMoney(currency, selectedDay.totalIncome)}" else "",
                                style = MaterialTheme.typography.labelMedium,
                                color = statusColor
                            )
                        }
                        Text(
                            text = ExecutiveAnalyticsEngine.formatMoney(currency, selectedDay.totalSpend),
                            style = MaterialTheme.typography.titleMedium,
                            color = if (selectedDay.totalSpend > 0.0) TerracottaAlert else OlivePositive,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    if (selectedDay.advice.isNotBlank()) {
                        Text(
                            text = selectedDay.advice,
                            style = MaterialTheme.typography.bodySmall,
                            color = InkSecondary
                        )
                    }

                    if (selectedDay.transactions.isNotEmpty()) {
                        AtelierHairline()
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            selectedDay.transactions.take(6).forEach { tx ->
                                val isDebit = tx.debit > 0.0
                                val isUncat = tx.category.equals("Uncategorized", ignoreCase = true)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onTapTransaction(tx) }
                                        .padding(vertical = 3.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text(
                                            text = tx.normalizedDescription.ifBlank { "(No description)" },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = InkPrimary,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (isUncat) "${tx.category} · Tap to label" else tx.category,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isUncat) CobaltInk else InkMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = if (isDebit) {
                                            "-${ExecutiveAnalyticsEngine.formatMoney(currency, tx.debit)}"
                                        } else {
                                            "+${ExecutiveAnalyticsEngine.formatMoney(currency, tx.credit)}"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (isDebit) TerracottaAlert else OlivePositive
                                    )
                                }
                            }
                            if (selectedDay.transactions.size > 6) {
                                Text(
                                    text = "+${selectedDay.transactions.size - 6} more in Transactions tab",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = InkMuted
                                )
                            }
                        }
                    }
                }
            }

            if (snapshot.dailyCoachingHeadline.isNotBlank() || snapshot.dailyCoachingSuggestions.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "CLARA'S DAILY COACHING",
                    style = MaterialTheme.typography.labelSmall,
                    color = CobaltInk
                )
                if (snapshot.dailyCoachingHeadline.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = snapshot.dailyCoachingHeadline,
                        style = MaterialTheme.typography.bodySmall,
                        color = InkPrimary,
                        fontWeight = FontWeight.Medium
                    )
                }
                Spacer(Modifier.height(4.dp))
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    snapshot.dailyCoachingSuggestions.take(3).forEach { tip ->
                        Text(
                            text = "• $tip",
                            style = MaterialTheme.typography.bodySmall,
                            color = InkSecondary
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onAskClaraAboutDailyExpenses,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = InkPrimary, contentColor = PaperOnInk),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(6.dp))
                Text("Ask Clara for Daily Plan", maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun SsfVaultAtelierSection(
    ssf: SsfSummary,
    plan: SsfLoanPayoffPlan?,
    currency: String,
    assistantName: String,
    onUpdateSsfPlan: (targetMonths: Int, lumpSum: Double, loanRatePct: Double, savingsRatePct: Double) -> Unit,
    onAskClaraAboutSsfLoan: () -> Unit
) {
    var showRateEditor by remember { mutableStateOf(false) }
    var showCustomMonthsDialog by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // 1. SSF Balance Statement Sheet
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AtelierKickerRow(
                kicker = "SOCIAL SECURITY FUND // ${ssf.contributedMonths} MONTHS CONTRIBUTED"
            )
            AtelierSheet {
                Text(
                    text = "SAVINGS",
                    style = MaterialTheme.typography.labelSmall,
                    color = OlivePositive
                )
                Spacer(Modifier.height(6.dp))
                SsfLedgerRow("Refundable Savings", ExecutiveAnalyticsEngine.formatMoney(currency, ssf.refundableAmount), OlivePositive, bold = true)
                SsfLedgerRow("Pension Amount", ExecutiveAnalyticsEngine.formatMoney(currency, ssf.pensionAmount), InkPrimary)
                SsfLedgerRow("Retirement Amount", ExecutiveAnalyticsEngine.formatMoney(currency, ssf.retirementAmount), InkPrimary)
                SsfLedgerRow("Posted Interest", ExecutiveAnalyticsEngine.formatMoney(currency, ssf.interestAmount), InkPrimary)
                SsfLedgerRow("FY Accrued Interest", ExecutiveAnalyticsEngine.formatMoney(currency, ssf.accruedInterest), CobaltInk)

                Spacer(Modifier.height(10.dp))
                AtelierHairline()
                Spacer(Modifier.height(10.dp))

                Text(
                    text = "SPECIAL LOAN & EQUITY",
                    style = MaterialTheme.typography.labelSmall,
                    color = TerracottaAlert
                )
                Spacer(Modifier.height(6.dp))
                SsfLedgerRow("Loan Applied Period", if (ssf.loanAppliedPeriod > 0) "${ssf.loanAppliedPeriod}" else "—", InkPrimary)
                SsfLedgerRow("Due Principal", ExecutiveAnalyticsEngine.formatMoney(currency, ssf.duePrincipal), InkPrimary)
                SsfLedgerRow("Account Interest Due", ExecutiveAnalyticsEngine.formatMoney(currency, ssf.accountInterest), InkPrimary)
                SsfLedgerRow("Total Loan Due", ExecutiveAnalyticsEngine.formatMoney(currency, ssf.totalDueAmount), TerracottaAlert, bold = true)

                Spacer(Modifier.height(10.dp))
                AtelierHairline()
                Spacer(Modifier.height(10.dp))

                SsfLedgerRow("Net Equity (Savings − Loan)", ExecutiveAnalyticsEngine.formatMoney(currency, ssf.netEquity), OlivePositive, bold = true)
                SsfLedgerRow("Net Equity (incl. Accrued)", ExecutiveAnalyticsEngine.formatMoney(currency, ssf.netEquityWithAccrued), CobaltInk, bold = true)
                SsfLedgerRow(
                    "Interest Spread",
                    ExecutiveAnalyticsEngine.formatSignedMoney(currency, ssf.interestSpread),
                    if (ssf.interestSpread >= 0.0) OlivePositive else TerracottaAlert,
                    bold = true
                )
            }
        }

        // 2. Interactive Payoff Planner
        if (plan != null) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AtelierKickerRow(
                    kicker = String.format(
                        Locale.US,
                        "LOAN PLANNER // %.2f%% LOAN · %.2f%% RETURN",
                        plan.annualLoanRatePct,
                        plan.annualSavingsReturnPct
                    ),
                    trailing = {
                        Text(
                            text = "Edit Rates",
                            style = MaterialTheme.typography.labelMedium,
                            color = CobaltInk,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable { showRateEditor = true }
                        )
                    }
                )

                // Midnight Sapphire Payoff Spotlight Jewel Slab
                AtelierJewelSlab(
                    cornerRadius = 18.dp,
                    contentPadding = PaddingValues(18.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "SUGGESTED MONTHLY PAYMENT",
                                style = MaterialTheme.typography.labelSmall,
                                color = MutedOnInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            Surface(
                                shape = CircleShape,
                                color = Color(0xFF72D596).copy(alpha = 0.18f),
                                border = BorderStroke(1.dp, Color(0xFF72D596).copy(alpha = 0.35f))
                            ) {
                                Text(
                                    text = "Clears ${plan.selectedScenario.payoffDateLabel}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color(0xFF9DF0BA),
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                )
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = "${ExecutiveAnalyticsEngine.formatMoney(currency, plan.selectedScenario.monthlyPayment)}/mo",
                                style = MaterialTheme.typography.displayMedium,
                                color = PaperOnInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = plan.selectedScenario.affordabilityLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = MutedOnInk
                            )
                        }

                        AtelierHairline(color = Color.White.copy(alpha = 0.14f))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("DAILY INTEREST BURN", style = MaterialTheme.typography.labelSmall, color = MutedOnInk)
                                Text(
                                    text = if (plan.appliedLumpSum > 0.0) {
                                        "${ExecutiveAnalyticsEngine.formatMoney(currency, plan.dailyInterestAfterLumpSum)}/d"
                                    } else {
                                        "${ExecutiveAnalyticsEngine.formatMoney(currency, plan.dailyInterestNow)}/d"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Color(0xFFFF9678)
                                )
                            }
                            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                                Text("EST. FUTURE INTEREST", style = MaterialTheme.typography.labelSmall, color = MutedOnInk)
                                Text(
                                    text = ExecutiveAnalyticsEngine.formatMoney(currency, plan.selectedScenario.totalFutureInterest),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = PaperOnInk
                                )
                                if (plan.selectedScenario.interestSavedVs36m >= 100.0) {
                                    Text(
                                        text = "Saves ${ExecutiveAnalyticsEngine.formatMoney(currency, plan.selectedScenario.interestSavedVs36m)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color(0xFF8BE0A9)
                                    )
                                }
                            }
                        }

                        // Ashad-End Deadline Callout
                        val ashadUrgent = plan.daysToAshadEnd <= 60
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (ashadUrgent) TerracottaAlert.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.10f),
                            border = BorderStroke(
                                1.dp,
                                if (ashadUrgent) Color(0xFFFF8664).copy(alpha = 0.55f) else Color.White.copy(alpha = 0.15f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = if (ashadUrgent) Color(0xFFFF9678) else Color(0xFFF3BA60),
                                    modifier = Modifier.size(16.dp).padding(top = 1.dp)
                                )
                                Text(
                                    text = String.format(
                                        Locale.US,
                                        "Ashad End (%s · %dd left): Clear ~%s FY interest (~%s/mo min) to avoid +%.0f%% penal rate (%.2f%%).",
                                        plan.nextAshadEndIso,
                                        plan.daysToAshadEnd,
                                        ExecutiveAnalyticsEngine.formatMoney(currency, plan.projectedInterestByAshadEnd),
                                        ExecutiveAnalyticsEngine.formatMoney(currency, plan.monthlyInterestOnlyForAshad),
                                        plan.penalRatePct,
                                        plan.annualLoanRatePct + plan.penalRatePct
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = PaperOnInk
                                )
                            }
                        }
                    }
                }

                // Controls & Scenarios Sheet
                AtelierSheet {
                    Text("TARGET HORIZON", style = MaterialTheme.typography.labelSmall, color = InkMuted)
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        plan.scenarios.forEach { sc ->
                            AtelierFilterChip(
                                selected = sc.months == plan.selectedTargetMonths,
                                label = sc.label,
                                onClick = {
                                    onUpdateSsfPlan(
                                        sc.months,
                                        plan.appliedLumpSum,
                                        plan.annualLoanRatePct,
                                        plan.annualSavingsReturnPct
                                    )
                                }
                            )
                        }
                        val isCustomHorizon = plan.scenarios.none { it.months == plan.selectedTargetMonths }
                        AtelierFilterChip(
                            selected = isCustomHorizon,
                            label = if (isCustomHorizon) "${plan.selectedTargetMonths}m Custom" else "Custom...",
                            selectedContainerColor = CobaltPrimary,
                            selectedLabelColor = PaperSurface,
                            onClick = { showCustomMonthsDialog = true }
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    Text("OPTIONAL LUMP-SUM NOW (0% PREPAYMENT FEE)", style = MaterialTheme.typography.labelSmall, color = InkMuted)
                    Spacer(Modifier.height(6.dp))
                    val lumpPresets = remember(plan.totalDueNow, plan.appliedLumpSum) {
                        val base = mutableListOf(0.0, 25_000.0, 50_000.0, 100_000.0)
                            .filter { it == 0.0 || it <= plan.totalDueNow }
                            .toMutableList()
                        if (plan.appliedLumpSum > 0.0 && base.none { abs(it - plan.appliedLumpSum) < 1.0 }) {
                            base.add(plan.appliedLumpSum)
                        }
                        base.sorted()
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        lumpPresets.forEach { amt ->
                            AtelierFilterChip(
                                selected = abs(plan.appliedLumpSum - amt) < 1.0,
                                label = if (amt <= 0.0) "None" else "$currency ${compactAmountLabel(amt)}",
                                selectedContainerColor = CobaltPrimary,
                                selectedLabelColor = PaperSurface,
                                onClick = {
                                    onUpdateSsfPlan(
                                        plan.selectedTargetMonths,
                                        amt,
                                        plan.annualLoanRatePct,
                                        plan.annualSavingsReturnPct
                                    )
                                }
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    AtelierHairline()
                    Spacer(Modifier.height(10.dp))
                    Text("SCENARIO COMPARISON", style = MaterialTheme.typography.labelSmall, color = InkMuted)
                    Spacer(Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        plan.scenarios.forEach { sc ->
                            val isSelected = sc.months == plan.selectedTargetMonths
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSelected) CobaltSoft else StoneSurface.copy(alpha = 0.55f))
                                    .clickable {
                                        onUpdateSsfPlan(
                                            sc.months,
                                            plan.appliedLumpSum,
                                            plan.annualLoanRatePct,
                                            plan.annualSavingsReturnPct
                                        )
                                    }
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = "${sc.label} · Clears ${sc.payoffDateLabel}",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (isSelected) CobaltInk else InkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (sc.interestSavedVs36m >= 100.0) {
                                            "Interest ${ExecutiveAnalyticsEngine.formatMoney(currency, sc.totalFutureInterest)} · Saves ${ExecutiveAnalyticsEngine.formatMoney(currency, sc.interestSavedVs36m)}"
                                        } else {
                                            "Interest ${ExecutiveAnalyticsEngine.formatMoney(currency, sc.totalFutureInterest)} · ${sc.affordabilityLabel}"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (sc.interestSavedVs36m >= 100.0) OlivePositive else InkMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = "${ExecutiveAnalyticsEngine.formatMoney(currency, sc.monthlyPayment)}/mo",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (isSelected) CobaltInk else InkPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    if (plan.claraHeadline.isNotBlank() || plan.claraTips.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "${assistantName.uppercase(Locale.US)}'S COACHING",
                            style = MaterialTheme.typography.labelSmall,
                            color = CobaltInk
                        )
                        if (plan.claraHeadline.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = plan.claraHeadline,
                                style = MaterialTheme.typography.bodySmall,
                                color = InkPrimary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            plan.claraTips.take(3).forEach { tip ->
                                Text(
                                    text = "• $tip",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = InkSecondary
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = onAskClaraAboutSsfLoan,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = CobaltPrimary, contentColor = PaperSurface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Ask $assistantName for SSF Plan", maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }

    if (showRateEditor && plan != null) {
        EditSsfRatesDialog(
            currentLoanRatePct = plan.annualLoanRatePct,
            currentSavingsRatePct = plan.annualSavingsReturnPct,
            onDismiss = { showRateEditor = false },
            onSave = { newLoanRate, newSavingsRate ->
                showRateEditor = false
                onUpdateSsfPlan(plan.selectedTargetMonths, plan.appliedLumpSum, newLoanRate, newSavingsRate)
            }
        )
    }

    if (showCustomMonthsDialog && plan != null) {
        CustomSsfMonthsDialog(
            currentMonths = plan.selectedTargetMonths,
            onDismiss = { showCustomMonthsDialog = false },
            onSave = { customMonths ->
                showCustomMonthsDialog = false
                onUpdateSsfPlan(customMonths, plan.appliedLumpSum, plan.annualLoanRatePct, plan.annualSavingsReturnPct)
            }
        )
    }
}

@Composable
private fun SsfLedgerRow(
    label: String,
    value: String,
    valueColor: Color,
    bold: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = InkSecondary,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            color = valueColor,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium
        )
    }
}

private fun formatEditorialDateHeader(dateIso: String): String {
    return runCatching {
        LocalDate.parse(dateIso)
            .format(DateTimeFormatter.ofPattern("EEE · dd MMM yyyy", Locale.US))
            .uppercase(Locale.US)
    }.getOrDefault(dateIso.uppercase(Locale.US))
}

private fun compactAmountLabel(amount: Double): String {
    return when {
        amount <= 0.0 -> "0"
        amount >= 100_000.0 -> String.format(Locale.US, "%.0fk", amount / 1000.0)
        amount >= 10_000.0 -> String.format(Locale.US, "%.0fk", amount / 1000.0)
        amount >= 1_000.0 -> String.format(Locale.US, "%.1fk", amount / 1000.0)
        else -> amount.toInt().toString()
    }
}
