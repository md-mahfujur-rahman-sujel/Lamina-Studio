package org.lamina.android.core.model

import kotlinx.serialization.Serializable

const val LAMINA_SCHEMA_VERSION_V2 = 2
const val LAMINA_SCHEMA_VERSION_V3 = 3
const val LAMINA_PACKAGE_FORMAT = "lamina-theme-package"
const val LAMINA_STANDARD_PACKAGE_TYPE = "standard-theme"

@Serializable
data class ThemeManifestV2(
    val schemaVersion: Int,
    val format: String = "",
    val packageType: String = "",
    val authoredBy: String = "",
    val targetRuntime: String = "",
    val id: String,
    val name: String,
    val version: String,
    val category: String = "iOS-Inspired",
    val description: String = "",
    val author: String = "Unknown",
    val appearance: String = "light",
    val components: ManifestComponents,
    val requirements: ManifestRequirements? = null,
    val compatibility: ManifestCompatibility? = null,
    val integrity: ManifestIntegrity? = null,
    val systemModifications: List<SystemModificationReference> = emptyList(),
)

@Serializable
data class ManifestComponents(
    val wallpapers: List<String> = emptyList(),
    val iconPackConfig: String? = null,
    val icons: List<String> = emptyList(),
    val fontDescriptor: String? = null,
    val fonts: List<String> = emptyList(),
    val launcher: String? = null,
    val typography: String? = null,
    val surface: String? = null,
    val animations: String? = null,
    val compatibility: String? = null,
    val systemSpec: String? = null,
) {
    fun allReferencedPaths(): List<String> = buildList {
        addAll(wallpapers)
        iconPackConfig?.let(::add)
        addAll(icons)
        fontDescriptor?.let(::add)
        addAll(fonts)
        launcher?.let(::add)
        typography?.let(::add)
        surface?.let(::add)
        animations?.let(::add)
        compatibility?.let(::add)
        systemSpec?.let(::add)
    }
}

@Serializable
data class ManifestRequirements(
    val rootRequired: Boolean = false,
    val minimumAndroidApi: Int = 26,
    val recommendedCapabilities: List<String> = emptyList(),
)

@Serializable
data class ManifestCompatibility(
    val verificationTier: String = "declared",
    val isHardwareScan: Boolean = false,
    val manufacturers: List<String> = emptyList(),
    val declaredProfile: DeclaredProfileSpec? = null,
    val deviceTestedBuilds: List<String> = emptyList(),
)

@Serializable
data class DeclaredProfileSpec(
    val oemId: String = "pixel-aosp",
    val manufacturer: String = "Unspecified",
    val model: String = "Generic / Unspecified",
    val androidApiLevel: Int = 33,
    val firmwareFingerprint: String = "Unverified / Not Scanned",
)

@Serializable
data class ManifestIntegrity(
    val algorithm: String = "SHA-256",
    val signed: Boolean = false,
    val note: String = "",
    val assets: Map<String, String> = emptyMap(),
)

@Serializable
data class LauncherConfig(
    val gridColumns: Int = 4,
    val iconSizePx: Int = 48,
    val maskShape: String = "squircle",
    val squircleCurvature: Int = 24,
    val dockMagnification: Boolean = true,
    val showIconLabels: Boolean = true,
    val supportedFormFactors: List<String> = listOf("phone", "tablet", "foldable", "desktop"),
    val tabletGridColumns: Int = 6,
    val foldableGridColumns: Int = 6,
    val landscapeGridColumns: Int = 6,
    val tabletDockMaxItems: Int = 6,
)

@Serializable
data class CustomGradientSpec(
    val enabled: Boolean = false,
    val stop1: String = "#0f172a",
    val stop2: String = "#1e3a8a",
    val stop3: String = "#0ea5e9",
    val angleDeg: Int = 145,
)

@Serializable
data class SurfaceConfig(
    val appearance: String = "light",
    val glassPreset: String = "subtle-frost",
    val glassBlurPx: Int = 22,
    val glassOpacity: Float = 0.72f,
    val glassSaturationPercent: Int = 125,
    val specularBorderOpacity: Float = 0.55f,
    val reducedTransparency: Boolean = false,
    val accentTintHex: String = "#007AFF",
    val customGradient: CustomGradientSpec = CustomGradientSpec(),
)

@Serializable
data class TypographyConfig(
    val fontFamily: String = "sf-pro-style",
    val displayWeight: Int = 600,
    val bodyWeight: Int = 400,
    val scale: Float = 1.0f,
    val letterSpacingEm: Float = -0.015f,
    val tabularNumerals: Boolean = true,
    val lockClockStyle: String = "classic-stack",
)

@Serializable
data class ComputedSpringMetrics(
    val dampingRatio: Float = 0.759f,
    val estimatedDurationMs: Int = 286,
    val overshootPercent: Float = 2.6f,
    val cssCubicBezier: String = "cubic-bezier(0.16, 0.959, 0.333, 1)",
)

@Serializable
data class AnimationConfig(
    val preset: String = "cupertino-smooth",
    val stiffness: Float = 340f,
    val damping: Float = 28f,
    val speedScale: Float = 1.0f,
    val velocityScale: Float = 1.0f,
    val blurIntensity: Float = 0.72f,
    val translationDp: Float = 18f,
    val rotationDegrees: Float = 0f,
    val reducedMotion: Boolean = false,
    val dynamicIslandMorph: Boolean = true,
    val predictiveBackCurve: Boolean = true,
    val windowScaleHook: Boolean = true,
    val computedMetrics: ComputedSpringMetrics = ComputedSpringMetrics(),
)

@Serializable
data class CompatibilityConfig(
    val verificationTier: String = "declared",
    val isDeviceScan: Boolean = false,
    val declaredOemProfile: String = "pixel-aosp",
    val manufacturer: String = "Google",
    val model: String = "Generic / Unspecified",
    val minimumAndroidApi: Int = 33,
    val firmwareFingerprint: String = "Unverified / Not Scanned",
    val deviceTestedBuilds: List<String> = emptyList(),
)

@Serializable
data class SystemSpecConfig(
    val operatingMode: String = "standard",
    val requiresRoot: Boolean = false,
    val modifiesSystemPartition: Boolean = false,
    val modifiesLockScreenSecurity: Boolean = false,
    val note: String = "",
)

@Serializable
data class IconPackConfig(
    val packStyle: String = "cupertino-glass",
    val maskShape: String = "squircle",
    val squircleCurvature: Int = 24,
    val iconCount: Int = 0,
    val icons: List<IconEntrySpec> = emptyList(),
)

@Serializable
data class IconEntrySpec(
    val id: String,
    val label: String,
    val asset: String,
)

@Serializable
data class FontDescriptor(
    val familyId: String = "sf-pro-style",
    val displayName: String = "San Francisco Pro",
    val category: String = "Neo-Grotesque",
    val androidFallbackFamily: String = "sans-serif",
    val bundledBinaryIncluded: Boolean = false,
    val bundledFontPath: String? = null,
    val licenseNote: String = "",
)
