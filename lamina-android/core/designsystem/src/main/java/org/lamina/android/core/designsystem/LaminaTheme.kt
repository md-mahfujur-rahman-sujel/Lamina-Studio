package org.lamina.android.core.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val CupertinoBlue = Color(0xFF007AFF)
val CupertinoBlueDark = Color(0xFF0A84FF)
val EmeraldSuccess = Color(0xFF10B981)
val AmberWarning = Color(0xFFF59E0B)
val CrimsonDanger = Color(0xFFEF4444)

private val LightColorScheme = lightColorScheme(
    primary = CupertinoBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0F0FF),
    onPrimaryContainer = Color(0xFF00326B),
    secondary = Color(0xFF475569),
    onSecondary = Color.White,
    background = Color(0xFFF4F6FA),
    onBackground = Color(0xFF0F172A),
    surface = Color.White,
    onSurface = Color(0xFF0F172A),
    secondaryContainer = Color(0xFFE3ECFA),
    onSecondaryContainer = Color(0xFF0F2A4D),
    tertiary = Color(0xFF6E5BFF),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE9E5FF),
    onTertiaryContainer = Color(0xFF1E1466),
    error = CrimsonDanger,
    onError = Color.White,
    errorContainer = Color(0xFFFFE1E1),
    onErrorContainer = Color(0xFF5C0A0A),
    surfaceVariant = Color(0xFFE8EDF5),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFD5DCE6),
    outlineVariant = Color(0xFFE3E8F0),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF8FAFD),
    surfaceContainer = Color(0xFFF1F4F9),
    surfaceContainerHigh = Color(0xFFEBEFF6),
    surfaceContainerHighest = Color(0xFFE5EAF2),
)

private val DarkColorScheme = darkColorScheme(
    primary = CupertinoBlueDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF0A2E57),
    onPrimaryContainer = Color(0xFFD0E7FF),
    secondary = Color(0xFF94A3B8),
    onSecondary = Color(0xFF0F172A),
    background = Color(0xFF090D16),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF121826),
    onSurface = Color(0xFFF1F5F9),
    secondaryContainer = Color(0xFF1B2A44),
    onSecondaryContainer = Color(0xFFD6E4FA),
    tertiary = Color(0xFF9D90FF),
    onTertiary = Color(0xFF1A1250),
    tertiaryContainer = Color(0xFF2B2468),
    onTertiaryContainer = Color(0xFFE6E2FF),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF3A0707),
    errorContainer = Color(0xFF5C1A1A),
    onErrorContainer = Color(0xFFFFDAD6),
    surfaceVariant = Color(0xFF1D2638),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF283349),
    outlineVariant = Color(0xFF1F2A3F),
    surfaceContainerLowest = Color(0xFF070A12),
    surfaceContainerLow = Color(0xFF0E1320),
    surfaceContainer = Color(0xFF151C2C),
    surfaceContainerHigh = Color(0xFF1B2335),
    surfaceContainerHighest = Color(0xFF232C41),
)

private val LaminaTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.8).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 21.sp,
        lineHeight = 27.sp,
        letterSpacing = (-0.3).sp,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.05.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.2.sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.4).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 25.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
)

@Composable
fun LaminaTheme(
    darkModeOverride: String = "system",
    accentTintHex: String = "#007AFF",
    content: @Composable () -> Unit,
) {
    val useDark = when (darkModeOverride.lowercase()) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val parsedAccent = parseHexColor(accentTintHex, if (useDark) CupertinoBlueDark else CupertinoBlue)
    val baseScheme = if (useDark) DarkColorScheme else LightColorScheme
    val onAccent = if (parsedAccent.luminance() > 0.6f) Color(0xFF0B1220) else Color.White
    val scheme = baseScheme.copy(
        primary = parsedAccent,
        onPrimary = onAccent,
        primaryContainer = lerp(parsedAccent, baseScheme.surface, if (useDark) 0.74f else 0.86f),
        onPrimaryContainer = if (useDark) Color(0xFFE6F0FF) else lerp(parsedAccent, Color.Black, 0.62f),
        secondaryContainer = lerp(parsedAccent, baseScheme.surface, if (useDark) 0.80f else 0.90f),
        onSecondaryContainer = if (useDark) Color(0xFFE6F0FF) else lerp(parsedAccent, Color.Black, 0.65f),
        surfaceTint = parsedAccent,
    )

    MaterialTheme(
        colorScheme = scheme,
        typography = LaminaTypography,
        content = content,
    )
}

fun parseHexColor(hex: String, fallback: Color = CupertinoBlue): Color {
    val clean = hex.trim().removePrefix("#")
    val parsed = clean.toLongOrNull(16) ?: return fallback
    return when (clean.length) {
        6 -> Color(0xFF000000L or parsed)
        8 -> Color(parsed)
        else -> fallback
    }
}
