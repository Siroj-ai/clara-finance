package com.personalsecretary.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.personalsecretary.app.data.DailyExpenseSummary
import com.personalsecretary.app.data.DailySpendStatus
import com.personalsecretary.app.data.ForecastRecommendation
import com.personalsecretary.app.data.ForwardMonthProjection
import com.personalsecretary.app.data.MonthlyCashFlow
import com.personalsecretary.app.ui.theme.AzureGlow
import com.personalsecretary.app.ui.theme.CobaltInk
import com.personalsecretary.app.ui.theme.CobaltPrimary
import com.personalsecretary.app.ui.theme.CobaltSoft
import com.personalsecretary.app.ui.theme.ControlBorder
import com.personalsecretary.app.ui.theme.HairlineRule
import com.personalsecretary.app.ui.theme.InkMuted
import com.personalsecretary.app.ui.theme.InkPrimary
import com.personalsecretary.app.ui.theme.InkSecondary
import com.personalsecretary.app.ui.theme.IrisGlow
import com.personalsecretary.app.ui.theme.OchreWarning
import com.personalsecretary.app.ui.theme.OlivePositive
import com.personalsecretary.app.ui.theme.OliveSoft
import com.personalsecretary.app.ui.theme.PaperOnInk
import com.personalsecretary.app.ui.theme.PaperSurface
import com.personalsecretary.app.ui.theme.SapphireMid
import com.personalsecretary.app.ui.theme.StoneSurface
import com.personalsecretary.app.ui.theme.StoneSurfaceDeep
import com.personalsecretary.app.ui.theme.TerracottaAlert
import com.personalsecretary.app.ui.theme.TerracottaSoft
import com.personalsecretary.app.ui.theme.UltramarineDeep
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Editorial ruled paper card with tight architectural corners and warm hairline framing.
 */
@Composable
fun AtelierSheet(
    modifier: Modifier = Modifier,
    containerColor: Color = PaperSurface,
    borderColor: Color = HairlineRule,
    cornerRadius: Dp = 14.dp,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(cornerRadius),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content
        )
    }
}

/**
 * Signature Midnight Sapphire -> Imperial Ultramarine jewel slab with a soft iridescent
 * iris/azure ambient glow and specular hairline border. Replaces flat black hero surfaces.
 */
@Composable
fun AtelierJewelSlab(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    contentPadding: PaddingValues = PaddingValues(20.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = InkPrimary,
        shadowElevation = 6.dp,
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = 0.24f),
                    Color(0xFF9EB5FF).copy(alpha = 0.14f),
                    Color.White.copy(alpha = 0.05f)
                )
            )
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colorStops = arrayOf(
                            0.0f to InkPrimary,
                            0.52f to SapphireMid,
                            1.0f to UltramarineDeep
                        )
                    )
                )
        ) {
            // Subtle iridescent top-right sapphire/iris aura + warm bottom-left silk sheen
            Canvas(modifier = Modifier.matchParentSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            IrisGlow.copy(alpha = 0.34f),
                            AzureGlow.copy(alpha = 0.14f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.90f, size.height * 0.12f),
                        radius = size.maxDimension * 0.62f
                    ),
                    radius = size.maxDimension * 0.62f,
                    center = Offset(size.width * 0.90f, size.height * 0.12f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFE08C63).copy(alpha = 0.13f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.08f, size.height * 0.92f),
                        radius = size.maxDimension * 0.45f
                    ),
                    radius = size.maxDimension * 0.45f,
                    center = Offset(size.width * 0.08f, size.height * 0.92f)
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(contentPadding),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content
            )
        }
    }
}

/**
 * Monospace editorial section kicker (e.g. "01 // DAILY VELOCITY") with optional trailing control.
 */
@Composable
fun AtelierKickerRow(
    kicker: String,
    modifier: Modifier = Modifier,
    kickerColor: Color = InkMuted,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = kicker,
            style = MaterialTheme.typography.labelSmall,
            color = kickerColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

@Composable
fun AtelierHairline(
    modifier: Modifier = Modifier,
    color: Color = HairlineRule
) {
    HorizontalDivider(
        modifier = modifier.fillMaxWidth(),
        thickness = 1.dp,
        color = color
    )
}

/**
 * Compact semantic status badge with an indicator dot.
 */
@Composable
fun AtelierStatusPill(
    label: String,
    dotColor: Color,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val content: @Composable () -> Unit = {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = CircleShape,
            color = containerColor,
            content = content
        )
    } else {
        Surface(
            modifier = modifier,
            shape = CircleShape,
            color = containerColor,
            content = content
        )
    }
}

/**
 * Recessed warm-stone segmented control with dark-ink active pill.
 */
@Composable
fun <T> AtelierSegmentedControl(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = StoneSurface,
        border = BorderStroke(1.dp, HairlineRule)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            options.forEach { (value, label) ->
                val isSelected = value == selected
                val bgColor by animateColorAsState(
                    targetValue = if (isSelected) InkPrimary else Color.Transparent,
                    label = "segment_bg"
                )
                val txtColor by animateColorAsState(
                    targetValue = if (isSelected) PaperOnInk else InkSecondary,
                    label = "segment_text"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(bgColor)
                        .clickable { onSelect(value) }
                        .padding(vertical = 9.dp, horizontal = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        color = txtColor,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Architectural flat budget runway bar with an optional expected month-pace notch.
 */
@Composable
fun AtelierRunwayBar(
    progress: Float,
    fillColor: Color,
    trackColor: Color,
    paceMarker: Float? = null,
    paceMarkerColor: Color = PaperOnInk,
    height: Dp = 7.dp,
    modifier: Modifier = Modifier
) {
    val clamped = progress.coerceIn(0f, 1f)
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
    ) {
        val radius = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(
            color = trackColor,
            topLeft = Offset.Zero,
            size = size,
            cornerRadius = radius
        )
        if (clamped > 0f) {
            drawRoundRect(
                color = fillColor,
                topLeft = Offset.Zero,
                size = Size(width = (size.width * clamped).coerceAtLeast(size.height), height = size.height),
                cornerRadius = radius
            )
        }
        if (paceMarker != null) {
            val x = (size.width * paceMarker.coerceIn(0.02f, 0.98f))
            drawLine(
                color = paceMarkerColor,
                start = Offset(x, -2.dp.toPx()),
                end = Offset(x, size.height + 2.dp.toPx()),
                strokeWidth = 2.dp.toPx()
            )
        }
    }
}

/**
 * Compact 7-day vertical velocity micro-bars for the Pulse bento card.
 */
@Composable
fun AtelierVelocitySparkBars(
    days: List<DailyExpenseSummary>,
    dailyCap: Double,
    modifier: Modifier = Modifier
) {
    val last7 = days.takeLast(7)
    if (last7.isEmpty()) return
    val maxSqrt = sqrt(maxOf(last7.maxOfOrNull { it.totalSpend } ?: 0.0, dailyCap * 1.25, 100.0))

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
    ) {
        if (dailyCap > 0.0) {
            val capY = size.height * (1f - (sqrt(dailyCap) / maxSqrt).toFloat().coerceIn(0.15f, 0.88f))
            drawLine(
                color = InkMuted.copy(alpha = 0.5f),
                start = Offset(0f, capY),
                end = Offset(size.width, capY),
                strokeWidth = 1.5f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 5f), 0f)
            )
        }
        val slotW = size.width / last7.size
        val barW = (slotW * 0.56f).coerceIn(5f, 16f)
        last7.forEachIndexed { idx, day ->
            val hFrac = if (day.totalSpend <= 0.0) {
                0.10f
            } else {
                (sqrt(day.totalSpend) / maxSqrt).toFloat().coerceIn(0.14f, 1f)
            }
            val barH = size.height * hFrac
            val color = when (day.status) {
                DailySpendStatus.NO_SPEND -> StoneSurfaceDeep
                DailySpendStatus.UNDER_BUDGET -> OlivePositive
                DailySpendStatus.WATCH -> OchreWarning
                DailySpendStatus.OVER_BUDGET -> TerracottaAlert
            }
            val x = idx * slotW + (slotW - barW) / 2f
            drawRoundRect(
                color = color,
                topLeft = Offset(x, size.height - barH),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(4f, 4f)
            )
        }
    }
}

/**
 * Editorial monthly inflow vs outflow dual-column chart.
 */
@Composable
fun AtelierMonthlyCashFlowChart(
    flows: List<MonthlyCashFlow>,
    modifier: Modifier = Modifier
) {
    if (flows.isEmpty()) {
        Text(
            text = "Sync Day Book to render monthly cash flow.",
            style = MaterialTheme.typography.bodySmall,
            color = InkMuted
        )
        return
    }
    val maxVal = flows.maxOf { maxOf(it.income, it.expense) }.coerceAtLeast(1.0)

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ChartLegendSwatch("Inflow", OlivePositive)
            ChartLegendSwatch("Outflow", TerracottaAlert)
        }
        Spacer(Modifier.height(14.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(138.dp)
        ) {
            val chartHeight = size.height - 6f
            // Subtle architectural baseline & midpoint guide
            drawLine(
                color = HairlineRule,
                start = Offset(0f, chartHeight),
                end = Offset(size.width, chartHeight),
                strokeWidth = 1.5f
            )
            drawLine(
                color = HairlineRule.copy(alpha = 0.7f),
                start = Offset(0f, chartHeight * 0.5f),
                end = Offset(size.width, chartHeight * 0.5f),
                strokeWidth = 1f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
            )

            val groupWidth = size.width / flows.size
            val barWidth = (groupWidth * 0.30f).coerceAtMost(24f)
            val gap = 5f

            flows.forEachIndexed { idx, f ->
                val centerX = groupWidth * idx + groupWidth / 2f
                val incH = ((f.income / maxVal) * (chartHeight - 6f)).toFloat().coerceAtLeast(3f)
                val expH = ((f.expense / maxVal) * (chartHeight - 6f)).toFloat().coerceAtLeast(3f)

                drawRoundRect(
                    color = OlivePositive,
                    topLeft = Offset(centerX - barWidth - gap / 2f, chartHeight - incH),
                    size = Size(barWidth, incH),
                    cornerRadius = CornerRadius(4f, 4f)
                )
                drawRoundRect(
                    color = TerracottaAlert,
                    topLeft = Offset(centerX + gap / 2f, chartHeight - expH),
                    size = Size(barWidth, expH),
                    cornerRadius = CornerRadius(4f, 4f)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            flows.forEach { f ->
                Text(
                    text = f.monthKey.takeLast(5),
                    style = MaterialTheme.typography.labelSmall,
                    color = InkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun ChartLegendSwatch(label: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(width = 10.dp, height = 6.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = InkSecondary
        )
    }
}

/**
 * Consistent Atelier filter pill (Cobalt active, warm stone/linen inactive — zero M3 lavender leak).
 */
@Composable
fun AtelierFilterChip(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selectedContainerColor: Color = InkPrimary,
    selectedLabelColor: Color = PaperOnInk
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(9.dp),
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = PaperSurface,
            labelColor = InkSecondary,
            selectedContainerColor = selectedContainerColor,
            selectedLabelColor = selectedLabelColor
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = HairlineRule,
            selectedBorderColor = selectedContainerColor,
            borderWidth = 1.dp,
            selectedBorderWidth = 1.dp
        )
    )
}

/**
 * High-contrast setting toggle row with clear ON (Cobalt) and OFF (Stone + crisp border) states.
 */
@Composable
fun AtelierSwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = InkPrimary,
                fontWeight = FontWeight.Medium
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = InkMuted
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = PaperSurface,
                checkedTrackColor = CobaltPrimary,
                checkedBorderColor = CobaltPrimary,
                uncheckedThumbColor = InkSecondary,
                uncheckedTrackColor = StoneSurface,
                uncheckedBorderColor = ControlBorder
            )
        )
    }
}

@Composable
fun atelierTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = InkPrimary,
    unfocusedTextColor = InkPrimary,
    focusedContainerColor = PaperSurface,
    unfocusedContainerColor = StoneSurface.copy(alpha = 0.55f),
    focusedBorderColor = CobaltPrimary,
    unfocusedBorderColor = HairlineRule,
    focusedLabelColor = CobaltInk,
    unfocusedLabelColor = InkMuted,
    cursorColor = CobaltPrimary,
    focusedPlaceholderColor = InkMuted,
    unfocusedPlaceholderColor = InkMuted
)

/**
 * Editorial projected balance trajectory chart: Now -> Month-End -> Forward Months,
 * rendered with a shaded low/high confidence band and a dashed Cobalt forecast path.
 */
@Composable
fun AtelierForecastTrajectoryChart(
    currentBalance: Double,
    monthEndBalance: Double,
    monthEndLow: Double,
    monthEndHigh: Double,
    forwardMonths: List<ForwardMonthProjection>,
    currency: String,
    modifier: Modifier = Modifier
) {
    if (forwardMonths.isEmpty()) return

    data class TrajectoryPoint(
        val label: String,
        val base: Double,
        val low: Double,
        val high: Double,
        val isActual: Boolean
    )

    val points = buildList {
        add(TrajectoryPoint("Now", currentBalance, currentBalance, currentBalance, true))
        add(TrajectoryPoint("End", monthEndBalance, monthEndLow, monthEndHigh, false))
        forwardMonths.forEach { m ->
            add(
                TrajectoryPoint(
                    label = m.monthLabel.substringBefore(' '),
                    base = m.projectedClosingBalance,
                    low = m.projectedLowBalance,
                    high = m.projectedHighBalance,
                    isActual = false
                )
            )
        }
    }

    val minVal = points.minOf { minOf(it.low, it.base) }
    val maxVal = points.maxOf { maxOf(it.high, it.base) }
    val range = (maxVal - minVal).coerceAtLeast(1_000.0)
    val paddedMin = minVal - range * 0.12
    val paddedMax = maxVal + range * 0.12
    val span = (paddedMax - paddedMin).coerceAtLeast(1.0)

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                ChartLegendSwatch("Projected Path", CobaltPrimary)
                ChartLegendSwatch("Range Band", CobaltPrimary.copy(alpha = 0.25f))
            }
            Text(
                text = "Peak ${formatCompactCurrency(currency, maxVal)}",
                style = MaterialTheme.typography.labelSmall,
                color = InkMuted
            )
        }
        Spacer(Modifier.height(10.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp)
        ) {
            val padX = 12.dp.toPx()
            val padTop = 10.dp.toPx()
            val padBottom = 10.dp.toPx()
            val usableW = (size.width - padX * 2f).coerceAtLeast(1f)
            val usableH = (size.height - padTop - padBottom).coerceAtLeast(1f)

            fun xAt(index: Int): Float = padX + (usableW * index.toFloat() / (points.size - 1).coerceAtLeast(1))
            fun yAt(value: Double): Float = padTop + usableH * (1f - ((value - paddedMin) / span).toFloat().coerceIn(0f, 1f))

            // Horizontal architectural guides
            listOf(0.0, 0.5, 1.0).forEach { frac ->
                val y = padTop + (usableH * frac.toFloat())
                drawLine(
                    color = HairlineRule,
                    start = Offset(padX, y),
                    end = Offset(size.width - padX, y),
                    strokeWidth = 1f,
                    pathEffect = if (frac == 0.5) PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f) else null
                )
            }

            // Confidence band polygon
            val bandPath = Path().apply {
                points.forEachIndexed { idx, p ->
                    val x = xAt(idx)
                    val y = yAt(p.high)
                    if (idx == 0) moveTo(x, y) else lineTo(x, y)
                }
                for (idx in points.lastIndex downTo 0) {
                    lineTo(xAt(idx), yAt(points[idx].low))
                }
                close()
            }
            drawPath(path = bandPath, color = CobaltPrimary.copy(alpha = 0.13f))

            // Dashed trajectory line
            val linePath = Path().apply {
                points.forEachIndexed { idx, p ->
                    val x = xAt(idx)
                    val y = yAt(p.base)
                    if (idx == 0) moveTo(x, y) else lineTo(x, y)
                }
            }
            drawPath(
                path = linePath,
                color = CobaltPrimary,
                style = Stroke(
                    width = 2.6.dp.toPx(),
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 7f), 0f)
                )
            )

            // Data point nodes
            points.forEachIndexed { idx, p ->
                val center = Offset(xAt(idx), yAt(p.base))
                drawCircle(
                    color = PaperSurface,
                    radius = 5.dp.toPx(),
                    center = center
                )
                drawCircle(
                    color = if (p.isActual) InkPrimary else CobaltPrimary,
                    radius = 3.5.dp.toPx(),
                    center = center
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            points.forEach { p ->
                Text(
                    text = p.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (p.isActual) InkPrimary else InkMuted,
                    fontWeight = if (p.isActual) FontWeight.Bold else FontWeight.Normal,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
fun AtelierRecommendationRow(
    rec: ForecastRecommendation,
    modifier: Modifier = Modifier
) {
    val (accent, badgeBg) = when (rec.priority.uppercase(Locale.US)) {
        "HIGH" -> TerracottaAlert to TerracottaSoft
        "POSITIVE" -> OlivePositive to OliveSoft
        else -> CobaltInk to CobaltSoft
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = rec.category.uppercase(Locale.US),
                style = MaterialTheme.typography.labelSmall,
                color = accent,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )
            if (rec.impactLabel.isNotBlank()) {
                Surface(
                    shape = CircleShape,
                    color = badgeBg,
                    modifier = Modifier.widthIn(max = 176.dp)
                ) {
                    Text(
                        text = rec.impactLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = accent,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
            }
        }
        Text(
            text = rec.title,
            style = MaterialTheme.typography.titleSmall,
            color = InkPrimary
        )
        Text(
            text = rec.detail,
            style = MaterialTheme.typography.bodySmall,
            color = InkSecondary
        )
    }
}

private fun formatCompactCurrency(currency: String, amount: Double): String {
    val sign = if (amount < 0.0) "-" else ""
    val mag = abs(amount)
    val body = when {
        mag >= 1_000_000.0 -> String.format(Locale.US, "%.2fM", mag / 1_000_000.0)
        mag >= 100_000.0 -> String.format(Locale.US, "%.1fk", mag / 1_000.0)
        mag >= 1_000.0 -> String.format(Locale.US, "%.1fk", mag / 1_000.0)
        else -> String.format(Locale.US, "%.0f", mag)
    }
    return "$sign$currency $body"
}
