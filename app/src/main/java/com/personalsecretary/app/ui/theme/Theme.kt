package com.personalsecretary.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Clara Atelier — Warm Linen & Midnight Sapphire Editorial Palette.
 *
 * Replaces flat matte black with luminous deep jewel-toned Midnight Sapphire,
 * Imperial Ultramarine, and Electric Iris gradients set against warm cotton-linen paper.
 */
val LinenCanvas = Color(0xFFF6F2EA)
val PaperSurface = Color(0xFFFFFEFA)
val StoneSurface = Color(0xFFECE7DD)
val StoneSurfaceDeep = Color(0xFFDFD8CA)
val HairlineRule = Color(0xFFDFD8CC)
val ControlBorder = Color(0xFF888392)

// Deep Midnight Sapphire / Royal Indigo Ink (replaces flat charcoal/black everywhere)
val InkPrimary = Color(0xFF172047)
val InkElevated = Color(0xFF23306B)
val SapphireMid = Color(0xFF1E2B66)
val UltramarineDeep = Color(0xFF2B3E94)
val IrisGlow = Color(0xFF635BFF)
val AzureGlow = Color(0xFF3E8BFF)

val InkSecondary = Color(0xFF454B66)
val InkMuted = Color(0xFF727892)
val PaperOnInk = Color(0xFFF9F7F2)
val MutedOnInk = Color(0xFFB3BFE4)

val CobaltPrimary = Color(0xFF2A54EC)
val CobaltSoft = Color(0xFFE6EDFE)
val CobaltInk = Color(0xFF1939AD)

val IrisAccent = Color(0xFF6B46E5)
val IrisSoft = Color(0xFFEEE8FE)

val TerracottaAlert = Color(0xFFC84B28)
val TerracottaSoft = Color(0xFFFAEAE4)

val OlivePositive = Color(0xFF246D42)
val OliveSoft = Color(0xFFE3F2E8)

val OchreWarning = Color(0xFFA76715)
val OchreSoft = Color(0xFFFAF0DE)

private val ClaraAtelierColorScheme = lightColorScheme(
    primary = CobaltPrimary,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = CobaltSoft,
    onPrimaryContainer = CobaltInk,
    secondary = InkPrimary,
    onSecondary = PaperOnInk,
    secondaryContainer = StoneSurface,
    onSecondaryContainer = InkPrimary,
    tertiary = IrisAccent,
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = IrisSoft,
    onTertiaryContainer = Color(0xFF381F91),
    background = LinenCanvas,
    onBackground = InkPrimary,
    surface = PaperSurface,
    onSurface = InkPrimary,
    surfaceVariant = StoneSurface,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = PaperSurface,
    surfaceContainerLow = Color(0xFFFBF8F3),
    surfaceContainer = LinenCanvas,
    surfaceContainerHigh = StoneSurface,
    surfaceContainerHighest = StoneSurfaceDeep,
    outline = ControlBorder,
    outlineVariant = HairlineRule,
    error = TerracottaAlert,
    onError = Color(0xFFFFFFFF),
    errorContainer = TerracottaSoft,
    onErrorContainer = Color(0xFF6B220F),
    inverseSurface = InkPrimary,
    inverseOnSurface = PaperOnInk,
    inversePrimary = Color(0xFFA4BAFF)
)

private val ClaraAtelierTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontSize = 36.sp,
        lineHeight = 42.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = (-0.8).sp,
        fontFeatureSettings = "tnum"
    ),
    displayMedium = TextStyle(
        fontFamily = FontFamily.Serif,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = (-0.5).sp,
        fontFeatureSettings = "tnum"
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Serif,
        fontSize = 23.sp,
        lineHeight = 29.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = (-0.3).sp,
        fontFeatureSettings = "tnum"
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.Serif,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = (-0.2).sp,
        fontFeatureSettings = "tnum"
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.Medium
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 15.5.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = "tnum"
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 13.5.sp,
        lineHeight = 19.sp,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = "tnum"
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Normal
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 13.5.sp,
        lineHeight = 20.5.sp,
        fontWeight = FontWeight.Normal
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.Normal
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 12.5.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = "tnum"
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.2.sp,
        fontFeatureSettings = "tnum"
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 10.5.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.9.sp,
        fontFeatureSettings = "tnum"
    )
)

private val ClaraAtelierShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

@Composable
fun ClaraAtelierTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ClaraAtelierColorScheme,
        typography = ClaraAtelierTypography,
        shapes = ClaraAtelierShapes,
        content = content
    )
}
