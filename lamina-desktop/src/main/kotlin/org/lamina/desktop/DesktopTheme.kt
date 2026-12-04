package org.lamina.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.Path
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Lamina Desktop visual identity. Mirrors the Android design system (same ink/blue palette,
 * same corner language) so Windows, Android and Studio read as one product. Follows the system
 * light/dark setting. [accent] lets the active theme tint the whole window.
 */
private val LightInk = Color(0xFF0F172A)
private val LightBackground = Color(0xFFF4F6FA)
private val DarkBackground = Color(0xFF090D16)
private val DarkSurface = Color(0xFF121826)

private val LaminaDesktopShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

private val LaminaDesktopTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.6).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 21.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 18.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.2.sp,
    ),
)

/** The Lamina mark: three stacked glass sheets, tinted with the accent. */
@Composable
fun LaminaMark(
    modifier: Modifier = Modifier.size(44.dp),
    accent: Color = MaterialTheme.colorScheme.primary,
) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        fun sheet(centerY: Float, alpha: Float) {
            val path = Path().apply {
                moveTo(w * 0.5f, centerY - h * 0.2f)
                lineTo(w * 0.92f, centerY)
                lineTo(w * 0.5f, centerY + h * 0.2f)
                lineTo(w * 0.08f, centerY)
                close()
            }
            drawPath(path, accent.copy(alpha = alpha))
        }
        sheet(h * 0.72f, 0.35f)
        sheet(h * 0.52f, 0.65f)
        sheet(h * 0.32f, 1f)
    }
}

/**
 * Soft entrance: the surface fades in while settling up from a small offset.
 * Use on static sections (not on lazy list items, which would replay while scrolling).
 */
@Composable
fun Modifier.laminaAppear(delayMillis: Int = 0): Modifier {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (delayMillis > 0) delay(delayMillis.toLong())
        progress.animateTo(1f, spring(dampingRatio = 0.85f, stiffness = 260f))
    }
    return this.graphicsLayer {
        alpha = progress.value.coerceIn(0f, 1f)
        translationY = (1f - progress.value) * 18.dp.toPx()
    }
}

@Composable
fun LaminaDesktopTheme(
    accent: Color = Color(0xFF007AFF),
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val onAccent = if (accent.luminance() > 0.6f) Color(0xFF0B1220) else Color.White
    val background = if (darkTheme) DarkBackground else LightBackground
    val surface = if (darkTheme) DarkSurface else Color.White
    val scheme = if (darkTheme) {
        darkColorScheme(
            primary = accent,
            onPrimary = onAccent,
            primaryContainer = lerp(accent, surface, 0.74f),
            onPrimaryContainer = Color(0xFFE6F0FF),
            secondary = Color(0xFF94A3B8),
            onSecondary = Color(0xFF0F172A),
            secondaryContainer = lerp(accent, surface, 0.80f),
            onSecondaryContainer = Color(0xFFE6F0FF),
            tertiary = Color(0xFF9D90FF),
            background = background,
            onBackground = Color(0xFFF1F5F9),
            surface = surface,
            onSurface = Color(0xFFF1F5F9),
            surfaceVariant = Color(0xFF1D2638),
            onSurfaceVariant = Color(0xFF94A3B8),
            surfaceTint = accent,
            outline = Color(0xFF283349),
            outlineVariant = Color(0xFF1F2A3F),
            surfaceContainerLowest = Color(0xFF070A12),
            surfaceContainerLow = Color(0xFF0E1320),
            surfaceContainer = Color(0xFF151C2C),
            surfaceContainerHigh = Color(0xFF1B2335),
            surfaceContainerHighest = Color(0xFF232C41),
        )
    } else {
        lightColorScheme(
            primary = accent,
            onPrimary = onAccent,
            primaryContainer = lerp(accent, surface, 0.86f),
            onPrimaryContainer = lerp(accent, Color.Black, 0.62f),
            secondary = Color(0xFF475569),
            onSecondary = Color.White,
            secondaryContainer = lerp(accent, surface, 0.90f),
            onSecondaryContainer = lerp(accent, Color.Black, 0.65f),
            tertiary = Color(0xFF6E5BFF),
            background = background,
            onBackground = LightInk,
            surface = surface,
            onSurface = LightInk,
            surfaceVariant = Color(0xFFE8EDF5),
            onSurfaceVariant = Color(0xFF475569),
            surfaceTint = accent,
            outline = Color(0xFFD5DCE6),
            outlineVariant = Color(0xFFE3E8F0),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = Color(0xFFF8FAFD),
            surfaceContainer = Color(0xFFF1F4F9),
            surfaceContainerHigh = Color(0xFFEBEFF6),
            surfaceContainerHighest = Color(0xFFE5EAF2),
        )
    }

    MaterialTheme(
        colorScheme = scheme,
        typography = LaminaDesktopTypography,
        shapes = LaminaDesktopShapes,
        content = content,
    )
}
