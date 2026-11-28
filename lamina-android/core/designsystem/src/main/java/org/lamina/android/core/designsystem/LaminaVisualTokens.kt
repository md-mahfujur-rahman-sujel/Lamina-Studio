package org.lamina.android.core.designsystem

import android.graphics.Typeface
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.lamina.android.core.model.InstalledTheme
import org.lamina.android.core.model.LauncherGridConfig
import java.io.File

/**
 * Shared color, glass, blur, corner-radius, shadow, typography, and icon shape tokens
 * consumed by BOTH the real native Lamina Launcher and SimulatedDevicePreview so previews
 * and live home surfaces render with identical visual rules.
 */
data class LaminaVisualTokens(
    val isDark: Boolean,
    val accentColor: Color,
    val surfacePrimary: Color,
    val surfaceSecondary: Color,
    val glassContainerColor: Color,
    val glassBorderColor: Color,
    val dockContainerColor: Color,
    val folderContainerColor: Color,
    val textOnWallpaper: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val glassOpacity: Float,
    val blurRadiusDp: Dp,
    val supportsRealBlur: Boolean,
    val reducedEffectsActive: Boolean,
    val cardCornerRadius: Dp,
    val dockCornerRadius: Dp,
    val iconCornerRadius: Dp,
    val shadowElevation: Dp,
    val gradientStops: List<Color>,
    val iconAdaptiveBackground: Color,
    val fontFamily: FontFamily,
    val displayFontWeight: FontWeight,
    val bodyFontWeight: FontWeight,
    val typographyScale: Float,
    val tabularNumerals: Boolean,
    val lockClockStyle: String,
    val bundledTypefaceLoaded: Boolean,
    val typographyScopeNote: String,
)

object LaminaTokenEngine {

    /**
     * Pure non-Compose typography loader supporting validated .ttf and .otf files only.
     * WOFF2 containers are explicitly never passed to Typeface.createFromFile and always
     * return Android family fallbacks with an honest compatibility note.
     */
    fun resolveTypographyToken(
        theme: InstalledTheme?,
    ): TypographyResolution {
        val bundledPath = theme?.bundledFontPath
        val bundledFile = bundledPath?.let(::File)?.takeIf { it.exists() && it.isFile }
        val isSupportedExtension = bundledFile != null &&
            theme.fontRenderableOnAndroid &&
            (bundledFile.name.endsWith(".ttf", ignoreCase = true) ||
                bundledFile.name.endsWith(".otf", ignoreCase = true))

        if (isSupportedExtension) {
            val loaded = runCatching { Typeface.createFromFile(bundledFile) }.getOrNull()
            if (loaded != null) {
                return TypographyResolution(
                    fontFamily = FontFamily(loaded),
                    bundledTypefaceLoaded = true,
                    note = "Using bundled ${bundledFile.name.substringAfterLast('.').uppercase()} inside Lamina UI & Launcher only (Android system font untouched).",
                )
            }
        }

        val familyId = theme?.typographyConfig?.fontFamily.orEmpty().lowercase()
        val fallbackId = theme?.fontDescriptor?.androidFallbackFamily.orEmpty().lowercase()
        val fallbackFamily = when {
            familyId.contains("serif") ||
                familyId.contains("fraunces") ||
                familyId.contains("playfair") ||
                fallbackId == "serif" -> FontFamily.Serif
            familyId.contains("mono") || fallbackId == "monospace" -> FontFamily.Monospace
            else -> FontFamily.SansSerif
        }

        val note = when {
            !bundledPath.isNullOrBlank() && bundledPath.endsWith(".woff2", ignoreCase = true) ->
                "WOFF2 container detected; Typeface.createFromFile supports TTF/OTF only, using system fallback inside Lamina."
            !bundledPath.isNullOrBlank() && !isSupportedExtension ->
                "Font asset unavailable or unverified; using system fallback inside Lamina."
            else ->
                "Using Android system family fallback inside Lamina UI & Launcher (system font untouched)."
        }

        return TypographyResolution(
            fontFamily = fallbackFamily,
            bundledTypefaceLoaded = false,
            note = note,
        )
    }

    fun computeIconCornerRadius(
        iconSizeDp: Int,
        maskShape: String,
        squircleCurvature: Int,
    ): Dp {
        val size = iconSizeDp.toFloat().coerceAtLeast(24f)
        return when (maskShape.lowercase()) {
            "circle" -> (size * 0.50f).dp
            "square" -> 4.dp
            "rounded" -> (size * 0.18f).dp
            else -> (size * (squircleCurvature.coerceIn(10, 50) / 100f)).coerceIn(8f, size * 0.45f).dp
        }
    }

    fun mapFontWeight(weight: Int): FontWeight = when {
        weight >= 700 -> FontWeight.Bold
        weight >= 600 -> FontWeight.SemiBold
        weight >= 500 -> FontWeight.Medium
        weight <= 300 -> FontWeight.Light
        else -> FontWeight.Normal
    }

    data class TypographyResolution(
        val fontFamily: FontFamily,
        val bundledTypefaceLoaded: Boolean,
        val note: String,
    )
}

@Composable
fun rememberLaminaVisualTokens(
    theme: InstalledTheme?,
    gridConfig: LauncherGridConfig = LauncherGridConfig(),
    darkModeOverride: String = "system",
    userAccentOverrideHex: String? = null,
    useDynamicSystemAccent: Boolean = false,
    reducedEffectsMode: Boolean = false,
    adaptiveIconBackgroundHex: String = "#1E293B",
): LaminaVisualTokens {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()

    val isDark = when (darkModeOverride.lowercase()) {
        "dark" -> true
        "light" -> false
        else -> theme?.surfaceConfig?.appearance?.equals("dark", ignoreCase = true) ?: systemDark
    }

    val dynamicAccent = if (useDynamicSystemAccent && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (isDark) dynamicDarkColorScheme(context).primary else dynamicLightColorScheme(context).primary
    } else {
        null
    }

    val effectiveReduced = reducedEffectsMode || (theme?.surfaceConfig?.reducedTransparency == true)
    val rawOpacity = theme?.surfaceConfig?.glassOpacity ?: 0.72f
    val glassOpacity = if (effectiveReduced) 0.92f else rawOpacity.coerceIn(0.28f, 0.95f)
    val dockOpacity = if (effectiveReduced) 0.94f else gridConfig.dockTranslucentAlpha.coerceIn(0.25f, 0.96f)

    val supportsRealBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !effectiveReduced
    val rawBlur = theme?.surfaceConfig?.glassBlurPx ?: 20
    val blurDp = if (supportsRealBlur) rawBlur.coerceIn(0, 28).dp else 0.dp

    val themeAccent = parseHexColor(theme?.surfaceConfig?.accentTintHex ?: "#007AFF")
    val accent = when {
        !userAccentOverrideHex.isNullOrBlank() -> parseHexColor(userAccentOverrideHex, themeAccent)
        dynamicAccent != null -> dynamicAccent
        else -> themeAccent
    }

    val surfacePrimary = if (isDark) Color(0xFF121826) else Color(0xFFFFFFFF)
    val surfaceSecondary = if (isDark) Color(0xFF1E293B) else Color(0xFFF1F5F9)
    val glassBase = if (isDark) Color(0xFF0F172A) else Color.White
    val borderOpacity = if (effectiveReduced) 0.25f else (theme?.surfaceConfig?.specularBorderOpacity ?: 0.45f).coerceIn(0.15f, 0.85f)

    val gradient = theme?.surfaceConfig?.customGradient
    val stop1 = parseHexColor(gradient?.stop1 ?: if (isDark) "#050814" else "#DBEAFE", if (isDark) Color(0xFF050814) else Color(0xFFDBEAFE))
    val stop2 = parseHexColor(gradient?.stop2 ?: if (isDark) "#0F172A" else "#93C5FD", accent)
    val stop3 = parseHexColor(gradient?.stop3 ?: if (isDark) "#1E3A8A" else "#EFF6FF", if (isDark) Color(0xFF1E3A8A) else Color(0xFFEFF6FF))

    val typo = remember(theme?.bundledFontPath, theme?.fontRenderableOnAndroid, theme?.typographyConfig?.fontFamily) {
        LaminaTokenEngine.resolveTypographyToken(theme)
    }

    val maskShape = theme?.iconPackConfig?.maskShape ?: theme?.launcherConfig?.maskShape ?: "squircle"
    val curvature = theme?.launcherConfig?.squircleCurvature ?: theme?.iconPackConfig?.squircleCurvature ?: 24
    val iconRadius = LaminaTokenEngine.computeIconCornerRadius(gridConfig.iconSizeDp, maskShape, curvature)

    return LaminaVisualTokens(
        isDark = isDark,
        accentColor = accent,
        surfacePrimary = surfacePrimary,
        surfaceSecondary = surfaceSecondary,
        glassContainerColor = glassBase.copy(alpha = glassOpacity),
        glassBorderColor = Color.White.copy(alpha = borderOpacity),
        dockContainerColor = glassBase.copy(alpha = dockOpacity),
        folderContainerColor = glassBase.copy(alpha = (glassOpacity * 0.88f).coerceIn(0.35f, 0.94f)),
        textOnWallpaper = Color.White,
        textPrimary = if (isDark) Color(0xFFF8FAFC) else Color(0xFF0F172A),
        textSecondary = if (isDark) Color(0xFFCBD5E1) else Color(0xFF475569),
        glassOpacity = glassOpacity,
        blurRadiusDp = blurDp,
        supportsRealBlur = supportsRealBlur,
        reducedEffectsActive = effectiveReduced,
        cardCornerRadius = (curvature * 0.9f).coerceIn(16f, 30f).dp,
        dockCornerRadius = (curvature * 1.1f).coerceIn(20f, 34f).dp,
        iconCornerRadius = iconRadius,
        shadowElevation = if (effectiveReduced) 0.dp else 6.dp,
        gradientStops = listOf(stop1, stop2, stop3),
        iconAdaptiveBackground = parseHexColor(adaptiveIconBackgroundHex, Color(0xFF1E293B)),
        fontFamily = typo.fontFamily,
        displayFontWeight = LaminaTokenEngine.mapFontWeight(theme?.typographyConfig?.displayWeight ?: 600),
        bodyFontWeight = LaminaTokenEngine.mapFontWeight(theme?.typographyConfig?.bodyWeight ?: 400),
        typographyScale = (theme?.typographyConfig?.scale ?: 1.0f).coerceIn(0.85f, 1.25f),
        tabularNumerals = theme?.typographyConfig?.tabularNumerals ?: true,
        lockClockStyle = theme?.typographyConfig?.lockClockStyle ?: "classic-stack",
        bundledTypefaceLoaded = typo.bundledTypefaceLoaded,
        typographyScopeNote = typo.note,
    )
}

fun Modifier.laminaBackdropBlur(tokens: LaminaVisualTokens): Modifier =
    if (tokens.supportsRealBlur && tokens.blurRadiusDp > 0.dp && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        this.blur(tokens.blurRadiusDp)
    } else {
        this
    }
