package com.personalsecretary.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.personalsecretary.app.data.ExecutiveAnalyticsEngine
import com.personalsecretary.app.data.ExecutiveInsight
import com.personalsecretary.app.data.ExecutiveSnapshot
import com.personalsecretary.app.data.GeminiForecastReport
import com.personalsecretary.app.data.InsightSeverity
import com.personalsecretary.app.data.SecretaryProfile
import com.personalsecretary.app.ui.components.AtelierHairline
import com.personalsecretary.app.ui.components.AtelierJewelSlab
import com.personalsecretary.app.ui.components.AtelierKickerRow
import com.personalsecretary.app.ui.components.AtelierRecommendationRow
import com.personalsecretary.app.ui.components.AtelierRunwayBar
import com.personalsecretary.app.ui.components.AtelierSheet
import com.personalsecretary.app.ui.components.AtelierStatusPill
import com.personalsecretary.app.ui.components.AtelierVelocitySparkBars
import com.personalsecretary.app.ui.components.formatExecutiveMarkdown
import com.personalsecretary.app.ui.theme.CobaltInk
import com.personalsecretary.app.ui.theme.CobaltPrimary
import com.personalsecretary.app.ui.theme.CobaltSoft
import com.personalsecretary.app.ui.theme.HairlineRule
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
import com.personalsecretary.app.ui.theme.TerracottaAlert
import com.personalsecretary.app.ui.theme.TerracottaSoft
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

@Composable
fun PulseScreen(
    snapshot: ExecutiveSnapshot,
    profile: SecretaryProfile,
    briefingText: String,
    isGeneratingBriefing: Boolean,
    forecastReport: GeminiForecastReport? = null,
    isGeneratingForecast: Boolean = false,
    hasGeminiKey: Boolean = false,
    isForecastStale: Boolean = false,
    isSyncingAll: Boolean,
    availableOtaVersion: String?,
    onOpenOtaSetup: () -> Unit,
    onGenerateBriefing: () -> Unit,
    onRefreshForecast: () -> Unit = {},
    onRefreshAll: () -> Unit,
    onOpenClara: (String?) -> Unit,
    onOpenLedgerOverview: () -> Unit,
    onOpenLedgerForecast: () -> Unit = {},
    onOpenLedgerFeed: () -> Unit = {},
    onOpenLedgerSsf: () -> Unit,
    onOpenBalanceGaps: (() -> Unit)? = null
) {
    val cur = profile.currencySymbol
    val today = remember { LocalDate.now() }
    val dateStamp = remember(today) {
        today.format(DateTimeFormatter.ofPattern("EEEE · dd MMM", Locale.US)).uppercase(Locale.US)
    }
    val greeting = remember {
        val hour = LocalTime.now().hour
        when {
            hour < 12 -> "Good morning"
            hour < 17 -> "Good afternoon"
            else -> "Good evening"
        }
    }

    val monthPaceMarker = remember(today) {
        (today.dayOfMonth.toFloat() / today.lengthOfMonth().coerceAtLeast(1).toFloat()).coerceIn(0.03f, 0.97f)
    }
    val budgetRatio = (snapshot.budgetUsedPercent / 100.0).toFloat().coerceIn(0f, 1f)
    val safeToday = (snapshot.dailyBudgetAllowance - snapshot.todaySpend).coerceAtLeast(0.0)
    val isBudgetOver = snapshot.budgetUsedPercent >= 95.0
    val isBudgetWatch = snapshot.budgetUsedPercent >= 78.0 && !isBudgetOver

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = navBottom + 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Minimalist Editorial Masthead
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "$dateStamp  ·  ${profile.secretaryName.uppercase(Locale.US)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$greeting, ${profile.userName}",
                        style = MaterialTheme.typography.headlineMedium,
                        color = InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    onClick = onRefreshAll,
                    enabled = !isSyncingAll,
                    shape = CircleShape,
                    color = PaperSurface,
                    border = BorderStroke(1.dp, HairlineRule),
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (isSyncingAll) {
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

        // 2. Slim OTA Update Ribbon (only when update available)
        if (!availableOtaVersion.isNullOrBlank()) {
            item {
                Surface(
                    onClick = onOpenOtaSetup,
                    shape = RoundedCornerShape(12.dp),
                    color = OchreSoft,
                    border = BorderStroke(1.dp, OchreWarning.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SystemUpdateAlt,
                            contentDescription = null,
                            tint = OchreWarning,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Clara v$availableOtaVersion available",
                                style = MaterialTheme.typography.titleSmall,
                                color = InkPrimary
                            )
                            Text(
                                text = "Open Studio to review notes & install OTA",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkSecondary
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = OchreWarning,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // 3. Signature Midnight Sapphire Safe-to-Spend Jewel Slab
        item {
            AtelierJewelSlab(
                cornerRadius = 20.dp,
                contentPadding = PaddingValues(20.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (snapshot.siddharthaBalance != 0.0 || snapshot.myraNabilBalance != 0.0) {
                                "CUMULATIVE LIQUID · ${snapshot.currentMonthKey.ifBlank { "ACTIVE" }}"
                            } else {
                                "LIQUID CASH · ${snapshot.currentMonthKey.ifBlank { "ACTIVE" }}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MutedOnInk
                        )
                        AtelierStatusPill(
                            label = when {
                                snapshot.hygieneReport.uniqueDebitRows == 0 -> "Awaiting Sync"
                                isBudgetOver -> "Over Cap"
                                isBudgetWatch -> "Watch Pace"
                                else -> "On Pace"
                            },
                            dotColor = when {
                                snapshot.hygieneReport.uniqueDebitRows == 0 -> Color(0xFF9EB5FF)
                                isBudgetOver -> Color(0xFFFF8664)
                                isBudgetWatch -> Color(0xFFF3BA60)
                                else -> Color(0xFF72D596)
                            },
                            containerColor = Color.White.copy(alpha = 0.12f),
                            contentColor = PaperOnInk
                        )
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenLedgerOverview),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.cumulativeLiquidBalance),
                            style = MaterialTheme.typography.displayLarge,
                            color = PaperOnInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (snapshot.siddharthaBalance != 0.0 || snapshot.myraNabilBalance != 0.0 || snapshot.clientPayableEscrowTotal > 0.0) {
                            val parts = buildList {
                                add("Nabil ${ExecutiveAnalyticsEngine.formatWholeMoney(cur, snapshot.debitBalance)}")
                                if (snapshot.siddharthaBalance != 0.0) {
                                    add("SBL ${ExecutiveAnalyticsEngine.formatWholeMoney(cur, snapshot.siddharthaBalance)}")
                                }
                                if (snapshot.myraNabilBalance != 0.0) {
                                    add("Myra ${ExecutiveAnalyticsEngine.formatWholeMoney(cur, snapshot.myraNabilBalance)}")
                                }
                                if (snapshot.cashWalletBalance > 0.0) {
                                    add("Cash ${ExecutiveAnalyticsEngine.formatWholeMoney(cur, snapshot.cashWalletBalance)}")
                                }
                            }
                            Text(
                                text = parts.joinToString(" · "),
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xFFB5C7FF),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (snapshot.clientPayableEscrowTotal > 0.0 || snapshot.unpaidShopCreditTotal > 0.0) {
                                Text(
                                    text = "True Spendable ${ExecutiveAnalyticsEngine.formatWholeMoney(cur, snapshot.trueSpendableCash)} (after escrow & khata)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFF3BA60),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Text(
                            text = if (snapshot.dailyBudgetAllowance > 0.0) {
                                if (snapshot.todaySpend <= snapshot.dailyBudgetAllowance) {
                                    "${ExecutiveAnalyticsEngine.formatWholeMoney(cur, safeToday)} safe today · Cap ${ExecutiveAnalyticsEngine.formatWholeMoney(cur, snapshot.dailyBudgetAllowance)}/d"
                                } else {
                                    "Over today's cap by ${ExecutiveAnalyticsEngine.formatWholeMoney(cur, snapshot.todaySpend - snapshot.dailyBudgetAllowance)}"
                                }
                            } else {
                                "Connect your Day Book in Studio to unlock live runway tracking"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MutedOnInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Architectural Budget Runway Bar with day-of-month pace notch
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        AtelierRunwayBar(
                            progress = budgetRatio,
                            fillColor = when {
                                isBudgetOver -> Color(0xFFFF8261)
                                isBudgetWatch -> Color(0xFFF3BA60)
                                else -> Color(0xFF6FA0FF)
                            },
                            trackColor = Color.White.copy(alpha = 0.14f),
                            paceMarker = monthPaceMarker,
                            paceMarkerColor = PaperOnInk.copy(alpha = 0.9f),
                            height = 7.dp
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${snapshot.budgetUsedPercent.toInt()}% of ${ExecutiveAnalyticsEngine.formatWholeMoney(cur, profile.monthlySpendBudget)} budget",
                                style = MaterialTheme.typography.labelMedium,
                                color = MutedOnInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "Spent ${ExecutiveAnalyticsEngine.formatWholeMoney(cur, snapshot.currentMonthExpense)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = PaperOnInk,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    AtelierHairline(color = Color.White.copy(alpha = 0.14f))

                    // Three-column mono ledger strip (whole-rupee precision avoids 6-digit truncation)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HeroMetricCell(
                            label = "CREDIT CARD",
                            value = ExecutiveAnalyticsEngine.formatWholeMoney(cur, abs(snapshot.creditCardBalance)),
                            accent = if (snapshot.creditCardBalance < 0.0) Color(0xFFFF9678) else PaperOnInk,
                            modifier = Modifier.weight(1f)
                        )
                        HeroMetricCell(
                            label = "30D BURN / D",
                            value = ExecutiveAnalyticsEngine.formatWholeMoney(cur, snapshot.dailyBurnRate30d),
                            accent = PaperOnInk,
                            modifier = Modifier.weight(1f)
                        )
                        HeroMetricCell(
                            label = "NET WORTH",
                            value = ExecutiveAnalyticsEngine.formatWholeMoney(cur, snapshot.netWorthEstimate),
                            accent = Color(0xFF8BE0A9),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Month-End Projection Strip (taps straight to Ledger -> Forecast)
                    snapshot.forecast?.let { fc ->
                        val me = fc.monthEnd
                        Surface(
                            onClick = onOpenLedgerForecast,
                            shape = RoundedCornerShape(12.dp),
                            color = Color.White.copy(alpha = 0.09f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.15f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "MONTH-END FORECAST · ${me.daysRemaining}D LEFT",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFFB5C7FF)
                                    )
                                    Text(
                                        text = "Est. ${ExecutiveAnalyticsEngine.formatCompactMoney(cur, me.projectedTotalSpend)} (${me.projectedBudgetPercent.toInt()}%) · Bal ${ExecutiveAnalyticsEngine.formatCompactMoney(cur, me.projectedClosingDebitBalance)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = PaperOnInk,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = "Open Forecast",
                                    tint = MutedOnInk,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    // Contextual Embedded Copilot Nudge Pill
                    Surface(
                        onClick = {
                            onOpenClara("Review my active month budget pace, today's spending, and tell me the top 2 concrete adjustments I should make this week.")
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = Color.White.copy(alpha = 0.13f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = Color(0xFFAABFFF),
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Ask ${profile.secretaryName}: Where can I trim spend?",
                                style = MaterialTheme.typography.labelMedium,
                                color = PaperOnInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = null,
                                tint = MutedOnInk,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }

        // 4. Asymmetric 2-Column Editorial Bento Strip (Equal Height)
        item {
            val ssf = snapshot.ssfSummary
            val hasSsf = ssf.refundableAmount > 0.0 || ssf.totalDueAmount > 0.0
            val ssfEquityRatio = if (hasSsf && ssf.refundableAmount > 0.0) {
                (ssf.netEquity / ssf.refundableAmount).toFloat().coerceIn(0f, 1f)
            } else 0f

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Left Tile: SSF Vault Equity
                AtelierSheet(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(onClick = onOpenLedgerSsf),
                    containerColor = PaperSurface,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Text(
                        text = "SSF VAULT",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkMuted
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = ExecutiveAnalyticsEngine.formatMoney(
                            cur,
                            if (hasSsf) ssf.netEquity else snapshot.investableSurplus
                        ),
                        style = MaterialTheme.typography.titleLarge,
                        color = InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (hasSsf) "Net equity" else "Est. surplus",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkMuted
                    )
                    Spacer(Modifier.weight(1f))
                    Spacer(Modifier.height(10.dp))
                    if (hasSsf) {
                        AtelierRunwayBar(
                            progress = ssfEquityRatio,
                            fillColor = CobaltPrimary,
                            trackColor = StoneSurface,
                            height = 5.dp
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Loan ${ExecutiveAnalyticsEngine.formatMoney(cur, ssf.totalDueAmount)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = InkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        Text(
                            text = "Open Ledger →",
                            style = MaterialTheme.typography.labelMedium,
                            color = CobaltInk,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                // Right Tile: 7-Day Daily Velocity Spark Bars
                AtelierSheet(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(onClick = onOpenLedgerOverview),
                    containerColor = StoneSurface,
                    borderColor = HairlineRule,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "DAILY PACE",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkMuted
                        )
                        val overToday = snapshot.dailyBudgetAllowance > 0.0 && snapshot.todaySpend > snapshot.dailyBudgetAllowance
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (overToday) TerracottaAlert else OlivePositive)
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.todaySpend),
                        style = MaterialTheme.typography.titleLarge,
                        color = InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Today · Yest ${ExecutiveAnalyticsEngine.formatWholeMoney(cur, snapshot.yesterdaySpend)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(10.dp))
                    if (snapshot.dailyExpenses14d.isNotEmpty()) {
                        AtelierVelocitySparkBars(
                            days = snapshot.dailyExpenses14d,
                            dailyCap = snapshot.dailyBudgetAllowance
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = "7d avg ${ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.avgDailySpend7d)}/d",
                            style = MaterialTheme.typography.labelMedium,
                            color = InkMuted
                        )
                    }
                }
            }
        }

        // 4A. Multi-Bank, IPO Hold, Client Escrow, Cash Wallet & Shop Khata Ribbon
        val pocketTiles = buildList<Triple<String, String, Pair<Color, Color>>> {
            if (snapshot.siddharthaBalance != 0.0) {
                add(
                    Triple(
                        "SIDDHARTHA BANK",
                        ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.siddharthaBalance),
                        CobaltSoft to CobaltInk
                    )
                )
            }
            if (snapshot.myraNabilBalance != 0.0) {
                add(
                    Triple(
                        "MYRA (NABIL)",
                        ExecutiveAnalyticsEngine.formatMoney(cur, snapshot.myraNabilBalance),
                        IrisSoft to IrisAccent
                    )
                )
            }
            if (snapshot.ipoActiveHoldTotal > 0.0) {
                add(
                    Triple(
                        "IPO HOLD (${snapshot.activeIpoHolds.size})",
                        ExecutiveAnalyticsEngine.formatWholeMoney(cur, snapshot.ipoActiveHoldTotal),
                        OchreSoft to OchreWarning
                    )
                )
            }
            if (snapshot.clientPayableEscrowTotal > 0.0 || snapshot.clientNetMarginTotal != 0.0) {
                add(
                    Triple(
                        if (snapshot.clientPayableEscrowTotal > 0.0) "PARTY ESCROW DUE" else "CLIENT MARGIN",
                        ExecutiveAnalyticsEngine.formatWholeMoney(
                            cur,
                            if (snapshot.clientPayableEscrowTotal > 0.0) snapshot.clientPayableEscrowTotal else snapshot.clientNetMarginTotal
                        ),
                        if (snapshot.clientPayableEscrowTotal > 0.0) (TerracottaSoft to TerracottaAlert) else (OliveSoft to OlivePositive)
                    )
                )
            }
            if (snapshot.cashWalletBalance != 0.0 || snapshot.cashWalletMonthSpend > 0.0) {
                add(
                    Triple(
                        "CASH WALLET",
                        ExecutiveAnalyticsEngine.formatWholeMoney(cur, snapshot.cashWalletBalance),
                        OliveSoft to OlivePositive
                    )
                )
            }
            if (snapshot.unpaidShopCreditTotal > 0.0) {
                add(
                    Triple(
                        "SHOP KHATA DUE",
                        ExecutiveAnalyticsEngine.formatWholeMoney(cur, snapshot.unpaidShopCreditTotal),
                        OchreSoft to OchreWarning
                    )
                )
            }
            if (snapshot.wifeCashMonthSpend > 0.0) {
                add(
                    Triple(
                        "CASH (WIFE) · MO",
                        ExecutiveAnalyticsEngine.formatWholeMoney(cur, snapshot.wifeCashMonthSpend),
                        IrisSoft to IrisAccent
                    )
                )
            }
            if (snapshot.otherBanksMonthSpend > 0.0 || snapshot.otherBanksBalance != 0.0) {
                add(
                    Triple(
                        if (snapshot.otherBanksBalance > 0.0) "OTHER BANKS BAL" else "OTHER BANKS · MO",
                        ExecutiveAnalyticsEngine.formatWholeMoney(
                            cur,
                            if (snapshot.otherBanksBalance > 0.0) snapshot.otherBanksBalance else snapshot.otherBanksMonthSpend
                        ),
                        CobaltSoft to CobaltInk
                    )
                )
            }
        }
        if (pocketTiles.isNotEmpty()) {
            item {
                AtelierSheet(
                    containerColor = PaperSurface,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        pocketTiles.chunked(2).forEach { rowTiles ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                rowTiles.forEach { (label, value, colors) ->
                                    Surface(
                                        onClick = onOpenLedgerFeed,
                                        shape = RoundedCornerShape(10.dp),
                                        color = colors.first,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.second,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = value,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = InkPrimary,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4B. Gemini AI Predictive Insights & Recommendations Card
        if (forecastReport != null) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AtelierKickerRow(
                        kicker = if (forecastReport.isAiGenerated) {
                            "GEMINI FORECAST // ${forecastReport.modelDisplayName.uppercase(Locale.US)}"
                        } else {
                            "FORECAST // LOCAL ENGINE"
                        },
                        kickerColor = CobaltInk,
                        trailing = {
                            if (!hasGeminiKey) {
                                Surface(
                                    onClick = onOpenOtaSetup,
                                    shape = CircleShape,
                                    color = CobaltPrimary
                                ) {
                                    Text(
                                        text = "Connect Gemini",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = PaperSurface,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            } else {
                                Surface(
                                    onClick = onRefreshForecast,
                                    enabled = !isGeneratingForecast,
                                    shape = CircleShape,
                                    color = CobaltSoft
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        if (isGeneratingForecast) {
                                            CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 2.dp, color = CobaltInk)
                                            Text("Predicting...", style = MaterialTheme.typography.labelMedium, color = CobaltInk, fontWeight = FontWeight.SemiBold)
                                        } else {
                                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = CobaltInk, modifier = Modifier.size(13.dp))
                                            Text(
                                                text = if (isForecastStale) "Update" else "Refresh",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = CobaltInk,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    )
                    AtelierSheet(contentPadding = PaddingValues(16.dp)) {
                        Text(
                            text = forecastReport.headline,
                            style = MaterialTheme.typography.titleLarge,
                            color = InkPrimary
                        )
                        if (forecastReport.riskFlag.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = forecastReport.riskFlag,
                                style = MaterialTheme.typography.bodySmall,
                                color = TerracottaAlert,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        if (forecastReport.recommendations.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            AtelierHairline()
                            forecastReport.recommendations.take(2).forEachIndexed { idx, rec ->
                                AtelierRecommendationRow(rec = rec)
                                if (idx == 0 && forecastReport.recommendations.size > 1) {
                                    AtelierHairline()
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Surface(
                            onClick = onOpenLedgerForecast,
                            shape = RoundedCornerShape(10.dp),
                            color = StoneSurface,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Open 6-Month Forecast & Earnings",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = InkPrimary
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = null,
                                    tint = CobaltInk,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 5. Clara's Editorial Dispatch (Left Cobalt Margin Rule — Magazine Column Style)
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = PaperSurface,
                border = BorderStroke(1.dp, HairlineRule),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                ) {
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .fillMaxHeight()
                            .background(CobaltPrimary)
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AtelierKickerRow(
                            kicker = "DISPATCH // ${profile.secretaryName.uppercase(Locale.US)}",
                            kickerColor = CobaltInk,
                            trailing = {
                                Surface(
                                    onClick = onGenerateBriefing,
                                    enabled = !isGeneratingBriefing,
                                    shape = CircleShape,
                                    color = CobaltSoft
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        if (isGeneratingBriefing) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(12.dp),
                                                strokeWidth = 2.dp,
                                                color = CobaltInk
                                            )
                                            Text(
                                                text = "Writing...",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = CobaltInk,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Rounded.AutoAwesome,
                                                contentDescription = null,
                                                tint = CobaltInk,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                text = "Refresh",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = CobaltInk,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            }
                        )

                        val resolvedBriefing = briefingText.ifBlank {
                            ExecutiveAnalyticsEngine.buildDeterministicBriefing(snapshot, profile)
                        }
                        val formattedBriefing = remember(resolvedBriefing) {
                            formatExecutiveMarkdown(
                                raw = resolvedBriefing,
                                boldColor = InkPrimary,
                                headingColor = CobaltInk
                            )
                        }
                        Text(
                            text = formattedBriefing,
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkSecondary
                        )

                        AtelierHairline()

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                onClick = {
                                    onOpenClara("Give me a concise spending and savings action plan for the next 7 days based on my current balance and monthly budget.")
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = InkPrimary,
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "7-Day Action Plan",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = PaperOnInk,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Surface(
                                onClick = {
                                    onOpenClara("Summarize my current balance sheet, active month budget status, and any spending leaks or balance gaps.")
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = StoneSurface,
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Ask ${profile.secretaryName}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = InkPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 6. Numbered Priority Signals Sheet (Editorial Ruled Ledger List)
        if (snapshot.insights.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AtelierKickerRow(
                        kicker = "SIGNALS // ${snapshot.insights.size} FLAGGED",
                        kickerColor = InkMuted
                    )
                    AtelierSheet(contentPadding = PaddingValues(0.dp)) {
                        snapshot.insights.forEachIndexed { idx, insight ->
                            val isBalanceGap = insight.id == "balance_gap" &&
                                onOpenBalanceGaps != null &&
                                snapshot.hygieneReport.balanceAnomalies.isNotEmpty()
                            EditorialSignalRow(
                                indexNumber = idx + 1,
                                insight = insight,
                                actionHint = if (isBalanceGap) {
                                    val c = snapshot.hygieneReport.balanceAnomalies.size
                                    "Inspect $c balance gap${if (c == 1) "" else "s"}"
                                } else null,
                                onClick = if (isBalanceGap) onOpenBalanceGaps else null
                            )
                            if (idx < snapshot.insights.lastIndex) {
                                AtelierHairline(modifier = Modifier.padding(horizontal = 16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroMetricCell(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MutedOnInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            color = accent,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun EditorialSignalRow(
    indexNumber: Int,
    insight: ExecutiveInsight,
    actionHint: String?,
    onClick: (() -> Unit)?
) {
    val (accent, badgeBg) = when (insight.severity) {
        InsightSeverity.POSITIVE -> OlivePositive to OliveSoft
        InsightSeverity.CAUTION -> TerracottaAlert to TerracottaSoft
        InsightSeverity.INFO -> CobaltInk to CobaltSoft
    }

    val rowModifier = if (onClick != null) {
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(16.dp)
    } else {
        Modifier
            .fillMaxWidth()
            .padding(16.dp)
    }

    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = badgeBg,
            modifier = Modifier.size(30.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = String.format(Locale.US, "%02d", indexNumber),
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = insight.title,
                style = MaterialTheme.typography.titleSmall,
                color = InkPrimary
            )
            Text(
                text = insight.detail,
                style = MaterialTheme.typography.bodySmall,
                color = InkSecondary
            )
            Text(
                text = insight.recommendation,
                style = MaterialTheme.typography.bodySmall,
                color = accent,
                fontWeight = FontWeight.Medium
            )
            if (!actionHint.isNullOrBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(top = 2.dp)
                ) {
                    Text(
                        text = actionHint,
                        style = MaterialTheme.typography.labelMedium,
                        color = CobaltInk,
                        fontWeight = FontWeight.SemiBold
                    )
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = CobaltInk,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}
