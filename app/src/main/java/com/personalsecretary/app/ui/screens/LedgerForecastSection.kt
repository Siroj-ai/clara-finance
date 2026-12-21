package com.personalsecretary.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.personalsecretary.app.data.CashFlowForecast
import com.personalsecretary.app.data.ExecutiveAnalyticsEngine
import com.personalsecretary.app.data.ExecutiveSnapshot
import com.personalsecretary.app.data.GeminiForecastReport
import com.personalsecretary.app.data.SecretaryProfile
import com.personalsecretary.app.ui.components.AtelierFilterChip
import com.personalsecretary.app.ui.components.AtelierForecastTrajectoryChart
import com.personalsecretary.app.ui.components.AtelierHairline
import com.personalsecretary.app.ui.components.AtelierJewelSlab
import com.personalsecretary.app.ui.components.AtelierKickerRow
import com.personalsecretary.app.ui.components.AtelierRecommendationRow
import com.personalsecretary.app.ui.components.AtelierRunwayBar
import com.personalsecretary.app.ui.components.AtelierSheet
import com.personalsecretary.app.ui.components.AtelierStatusPill
import com.personalsecretary.app.ui.theme.CobaltInk
import com.personalsecretary.app.ui.theme.CobaltPrimary
import com.personalsecretary.app.ui.theme.CobaltSoft
import com.personalsecretary.app.ui.theme.HairlineRule
import com.personalsecretary.app.ui.theme.InkElevated
import com.personalsecretary.app.ui.theme.InkMuted
import com.personalsecretary.app.ui.theme.InkPrimary
import com.personalsecretary.app.ui.theme.InkSecondary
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
import java.util.Locale
import kotlin.math.abs

@Composable
fun LedgerForecastSection(
    snapshot: ExecutiveSnapshot,
    profile: SecretaryProfile,
    forecast: CashFlowForecast?,
    report: GeminiForecastReport?,
    isGeneratingForecast: Boolean,
    forecastError: String?,
    hasGeminiKey: Boolean,
    isForecastStale: Boolean,
    onRefreshForecast: () -> Unit,
    onNavigateToStudio: () -> Unit,
    onAskClaraAboutForecast: () -> Unit
) {
    val cur = profile.currencySymbol
    var showSixMonths by rememberSaveable { mutableStateOf(false) }

    if (forecast == null) {
        AtelierSheet {
            Text(
                text = "Predictive Cash-Flow Forecast",
                style = MaterialTheme.typography.titleLarge,
                color = InkPrimary
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Sync your Day Book spreadsheet in Studio to unlock month-end predictions, 3–6 month cash runway curves, Debit Card earnings intelligence, and Gemini AI recommendations.",
                style = MaterialTheme.typography.bodyMedium,
                color = InkSecondary
            )
        }
        return
    }

    val m = forecast.monthEnd
    val e = forecast.earnings
    val visibleHorizon = if (showSixMonths) forecast.horizon6Months else forecast.horizon6Months.take(3)

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // 1. Midnight Sapphire Month-End Projection Jewel Slab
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
                        text = "MONTH-END · ${m.monthKey} · ${m.daysRemaining}D",
                        style = MaterialTheme.typography.labelSmall,
                        color = MutedOnInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    AtelierStatusPill(
                        label = "${forecast.confidenceLevel} Confidence",
                        dotColor = when (forecast.confidenceLevel) {
                            "High" -> Color(0xFF72D596)
                            "Medium" -> Color(0xFF9EB5FF)
                            else -> Color(0xFFF3BA60)
                        },
                        containerColor = Color.White.copy(alpha = 0.12f),
                        contentColor = PaperOnInk
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "Projected Closing Balance",
                        style = MaterialTheme.typography.labelMedium,
                        color = MutedOnInk
                    )
                    Text(
                        text = ExecutiveAnalyticsEngine.formatMoney(cur, m.projectedClosingDebitBalance),
                        style = MaterialTheme.typography.displayLarge,
                        color = PaperOnInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Band ${ExecutiveAnalyticsEngine.formatWholeMoney(cur, m.projectedBalanceLow)} to ${ExecutiveAnalyticsEngine.formatWholeMoney(cur, m.projectedBalanceHigh)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedOnInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                AtelierHairline(color = Color.White.copy(alpha = 0.14f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ForecastDarkMetric(
                        label = "EST. SPEND",
                        value = ExecutiveAnalyticsEngine.formatWholeMoney(cur, m.projectedTotalSpend),
                        sub = "${m.projectedBudgetPercent.toInt()}% of budget",
                        valueColor = if (m.budgetVariance < 0.0) Color(0xFFFF9678) else Color(0xFF8BE0A9),
                        modifier = Modifier.weight(1f)
                    )
                    ForecastDarkMetric(
                        label = "SAFE CAP / D",
                        value = ExecutiveAnalyticsEngine.formatWholeMoney(cur, m.safeDailyCapRemaining),
                        sub = "next ${m.daysRemaining}d",
                        valueColor = PaperOnInk,
                        modifier = Modifier.weight(1f)
                    )
                    ForecastDarkMetric(
                        label = "BILLS DUE",
                        value = ExecutiveAnalyticsEngine.formatWholeMoney(cur, m.expectedUpcomingBills),
                        sub = "recurring est.",
                        valueColor = if (m.expectedUpcomingBills > 0.0) Color(0xFFF3BA60) else PaperOnInk,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Weekday vs Weekend velocity strip (2 clean balanced columns — zero collision)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color.White.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = "WEEKDAY AVG",
                                style = MaterialTheme.typography.labelSmall,
                                color = MutedOnInk
                            )
                            Text(
                                text = "${ExecutiveAnalyticsEngine.formatWholeMoney(cur, m.weekdayAvgSpend)}/d",
                                style = MaterialTheme.typography.labelLarge,
                                color = PaperOnInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            Text(
                                text = "WEEKEND AVG",
                                style = MaterialTheme.typography.labelSmall,
                                color = MutedOnInk
                            )
                            Text(
                                text = "${ExecutiveAnalyticsEngine.formatWholeMoney(cur, m.weekendAvgSpend)}/d",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (m.weekendAvgSpend > m.weekdayAvgSpend * 1.2) Color(0xFFFF9678) else PaperOnInk,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // 2. Gemini AI Strategic Forecast & Action Recommendations
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AtelierKickerRow(
                kicker = if (report?.isAiGenerated == true) {
                    "GEMINI AI // ${report.modelDisplayName.uppercase(Locale.US)}"
                } else {
                    "INTELLIGENCE // LOCAL ENGINE"
                },
                kickerColor = CobaltInk,
                trailing = {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (!hasGeminiKey) {
                            Surface(
                                onClick = onNavigateToStudio,
                                shape = CircleShape,
                                color = CobaltPrimary
                            ) {
                                Text(
                                    text = "Add Gemini Key",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = PaperSurface,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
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
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    if (isGeneratingForecast) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(12.dp),
                                            strokeWidth = 2.dp,
                                            color = CobaltInk
                                        )
                                        Text("Analyzing...", style = MaterialTheme.typography.labelMedium, color = CobaltInk, fontWeight = FontWeight.SemiBold)
                                    } else {
                                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = CobaltInk, modifier = Modifier.size(13.dp))
                                        Text(
                                            text = if (isForecastStale) "Update AI" else "Refresh AI",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = CobaltInk,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            )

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
                        if (!forecastError.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = OchreSoft,
                                border = BorderStroke(1.dp, OchreWarning.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = forecastError,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = InkPrimary,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        if (report != null) {
                            Text(
                                text = report.headline,
                                style = MaterialTheme.typography.titleLarge,
                                color = InkPrimary
                            )

                            if (report.riskFlag.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = TerracottaSoft,
                                    border = BorderStroke(1.dp, TerracottaAlert.copy(alpha = 0.30f)),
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
                                            tint = TerracottaAlert,
                                            modifier = Modifier.size(16.dp).padding(top = 1.dp)
                                        )
                                        Text(
                                            text = report.riskFlag,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = InkPrimary,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            }

                            DiagnosisBlock("SPENDING DIAGNOSIS", report.spendingDiagnosis)
                            DiagnosisBlock("EARNINGS & SALARY", report.earningsDiagnosis)
                            DiagnosisBlock("3–6 MONTH OUTLOOK", report.outlook3To6Months)

                            if (report.recommendations.isNotEmpty()) {
                                AtelierHairline()
                                Text(
                                    text = "RECOMMENDED ACTIONS",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = InkMuted
                                )
                                Column {
                                    report.recommendations.forEachIndexed { idx, rec ->
                                        AtelierRecommendationRow(rec = rec)
                                        if (idx < report.recommendations.lastIndex) {
                                            AtelierHairline()
                                        }
                                    }
                                }
                            }
                        }

                        Button(
                            onClick = onAskClaraAboutForecast,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = CobaltPrimary, contentColor = PaperSurface),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Explore What-If Scenarios with ${profile.secretaryName}", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }

        // 3. 3–6 Month Balance Trajectory Chart & Projection Table
        if (forecast.horizon6Months.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AtelierKickerRow(
                    kicker = "RUNWAY // ${String.format(Locale.US, "%.1f", forecast.runwayMonthsAtCurrentBurn)} MO AT CURRENT BURN",
                    trailing = {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            AtelierFilterChip(
                                selected = !showSixMonths,
                                label = "3M",
                                onClick = { showSixMonths = false }
                            )
                            AtelierFilterChip(
                                selected = showSixMonths,
                                label = "6M",
                                onClick = { showSixMonths = true }
                            )
                        }
                    }
                )
                AtelierSheet {
                    AtelierForecastTrajectoryChart(
                        currentBalance = snapshot.debitBalance,
                        monthEndBalance = m.projectedClosingDebitBalance,
                        monthEndLow = m.projectedBalanceLow,
                        monthEndHigh = m.projectedBalanceHigh,
                        forwardMonths = visibleHorizon,
                        currency = cur
                    )
                    Spacer(Modifier.height(12.dp))
                    AtelierHairline()
                    Spacer(Modifier.height(10.dp))

                    val netTarget = if (showSixMonths) forecast.projectedSavings6m else forecast.projectedSavings3m
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (showSixMonths) "6-Month Projected Net" else "3-Month Projected Net",
                            style = MaterialTheme.typography.titleSmall,
                            color = InkPrimary
                        )
                        Text(
                            text = ExecutiveAnalyticsEngine.formatSignedMoney(cur, netTarget),
                            style = MaterialTheme.typography.titleSmall,
                            color = if (netTarget >= 0.0) OlivePositive else TerracottaAlert,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        visibleHorizon.forEach { proj ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(StoneSurface.copy(alpha = 0.55f))
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = proj.monthLabel,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = InkPrimary
                                    )
                                    Text(
                                        text = "In ${ExecutiveAnalyticsEngine.formatWholeMoney(cur, proj.projectedIncome)} · Out ${ExecutiveAnalyticsEngine.formatWholeMoney(cur, proj.projectedExpense)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = InkMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = ExecutiveAnalyticsEngine.formatMoney(cur, proj.projectedClosingBalance),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = InkPrimary,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = ExecutiveAnalyticsEngine.formatSignedMoney(cur, proj.projectedNet),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (proj.projectedNet >= 0.0) OlivePositive else TerracottaAlert
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. Debit Card Earnings & Salary Intelligence
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AtelierKickerRow(
                kicker = "DEBIT CARD EARNINGS // STABILITY ${e.incomeStabilityScore}/100",
                trailing = {
                    if (abs(e.incomeTrendPercent) >= 1.0) {
                        AtelierStatusPill(
                            label = String.format(Locale.US, "%+.0f%% trend", e.incomeTrendPercent),
                            dotColor = if (e.incomeTrendPercent >= 0.0) OlivePositive else TerracottaAlert,
                            containerColor = if (e.incomeTrendPercent >= 0.0) OliveSoft else TerracottaSoft,
                            contentColor = if (e.incomeTrendPercent >= 0.0) OlivePositive else TerracottaAlert
                        )
                    }
                }
            )
            AtelierSheet {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Avg Monthly Earned", style = MaterialTheme.typography.labelMedium, color = InkMuted)
                        Text(
                            text = ExecutiveAnalyticsEngine.formatMoney(cur, e.avgMonthlyEarnedIncome),
                            style = MaterialTheme.typography.headlineSmall,
                            color = OlivePositive,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    e.expectedSalaryDayOfMonth?.let { day ->
                        AtelierStatusPill(
                            label = if (e.salaryReceivedThisMonth) "Salary Received" else "Payday ~Day $day",
                            dotColor = if (e.salaryReceivedThisMonth) OlivePositive else CobaltPrimary,
                            containerColor = if (e.salaryReceivedThisMonth) OliveSoft else CobaltSoft,
                            contentColor = if (e.salaryReceivedThisMonth) OlivePositive else CobaltInk
                        )
                    }
                }

                if (e.avgMonthlyEarnedIncome > 0.0) {
                    val salaryShare = (e.avgMonthlySalary / e.avgMonthlyEarnedIncome).toFloat().coerceIn(0f, 1f)
                    Spacer(Modifier.height(10.dp))
                    AtelierRunwayBar(
                        progress = salaryShare,
                        fillColor = OlivePositive,
                        trackColor = CobaltPrimary.copy(alpha = 0.75f),
                        height = 7.dp
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Salary: ${ExecutiveAnalyticsEngine.formatMoney(cur, e.avgMonthlySalary)}/mo",
                            style = MaterialTheme.typography.labelMedium,
                            color = OlivePositive,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Side/Other: ${ExecutiveAnalyticsEngine.formatMoney(cur, e.avgMonthlySideIncome)}/mo",
                            style = MaterialTheme.typography.labelMedium,
                            color = CobaltInk,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                if (e.topSources.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    AtelierHairline()
                    Spacer(Modifier.height(10.dp))
                    Text("TOP CREDIT SOURCES (6M)", style = MaterialTheme.typography.labelSmall, color = InkMuted)
                    Spacer(Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        e.topSources.forEach { src ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = src.label,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = InkPrimary,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${if (src.isSalary) "Salary" else "Side / Other"} · ${src.count} credit${if (src.count == 1) "" else "s"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = InkMuted
                                    )
                                }
                                Text(
                                    text = ExecutiveAnalyticsEngine.formatMoney(cur, src.totalAmount),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = OlivePositive,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }

        // 5. Category Velocity Drift & Recurring Cash-Flow Radar
        if (forecast.categoryDrifts.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AtelierKickerRow(kicker = "CATEGORY VELOCITY // VS 3-MONTH NORM")
                AtelierSheet(contentPadding = PaddingValues(0.dp)) {
                    forecast.categoryDrifts.forEachIndexed { idx, d ->
                        val color = if (d.isRising) TerracottaAlert else OlivePositive
                        val bg = if (d.isRising) TerracottaSoft else OliveSoft
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 11.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(d.category, style = MaterialTheme.typography.titleSmall, color = InkPrimary)
                                Text(
                                    text = "Est. ${ExecutiveAnalyticsEngine.formatMoney(cur, d.currentMonthProjected)} vs ${ExecutiveAnalyticsEngine.formatMoney(cur, d.threeMonthAverage)} avg",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = InkMuted
                                )
                            }
                            Surface(shape = CircleShape, color = bg) {
                                Text(
                                    text = String.format(Locale.US, "%+.0f%%", d.driftPercent),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = color,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                        if (idx < forecast.categoryDrifts.lastIndex) {
                            AtelierHairline(modifier = Modifier.padding(horizontal = 16.dp))
                        }
                    }
                }
            }
        }

        if (forecast.recurringItems.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AtelierKickerRow(kicker = "RECURRING RADAR // DETECTED FROM DEBIT CARD")
                AtelierSheet(contentPadding = PaddingValues(0.dp)) {
                    forecast.recurringItems.forEachIndexed { idx, item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 11.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = item.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = InkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${if (item.isIncome) "Income" else item.category} · ~Day ${item.typicalDayOfMonth} · seen ${item.monthsSeen}m",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = InkMuted
                                )
                            }
                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = (if (item.isIncome) "+" else "-") + ExecutiveAnalyticsEngine.formatMoney(cur, item.typicalAmount),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (item.isIncome) OlivePositive else TerracottaAlert,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (item.alreadyOccurredThisMonth) "Cleared" else "Expected",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (item.alreadyOccurredThisMonth) InkMuted else CobaltInk,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        if (idx < forecast.recurringItems.lastIndex) {
                            AtelierHairline(modifier = Modifier.padding(horizontal = 16.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ForecastDarkMetric(
    label: String,
    value: String,
    sub: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MutedOnInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, style = MaterialTheme.typography.titleSmall, color = valueColor, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(sub, style = MaterialTheme.typography.bodySmall, color = MutedOnInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun DiagnosisBlock(
    kicker: String,
    body: String
) {
    if (body.isBlank()) return
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = kicker,
            style = MaterialTheme.typography.labelSmall,
            color = InkMuted
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = InkSecondary
        )
    }
}
