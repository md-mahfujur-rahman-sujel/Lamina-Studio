package org.lamina.android.core.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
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
    surfaceVariant = Color(0xFFE8EDF5),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFD5DCE6),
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
    surfaceVariant = Color(0xFF1D2638),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF283349),
)

private val LaminaTypography = Typography(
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
    val scheme = baseScheme.copy(primary = parsedAccent)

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
