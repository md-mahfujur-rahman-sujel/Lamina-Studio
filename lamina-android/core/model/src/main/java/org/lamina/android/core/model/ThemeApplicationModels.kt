package org.lamina.android.core.model

import kotlinx.serialization.Serializable

enum class ThemeComponentType(val label: String) {
    LAUNCHER_WALLPAPER("Launcher Wallpaper"),
    SYSTEM_WALLPAPER_HOME("Android Home Wallpaper"),
    SYSTEM_WALLPAPER_LOCK("Android Lock Wallpaper"),
    ICON_MAPPINGS("Launcher Icon Pack"),
    TYPOGRAPHY("Launcher Typography"),
    COLOR_AND_GLASS("Color & Glass Surfaces"),
    LAUNCHER_LAYOUT("Home Grid & Dock Layout"),
    FOLDER_STYLE("Folder & Shape Geometry"),
}

enum class ComponentApplicationScope(val label: String) {
    LAMINA_LAUNCHER("Applied to Lamina Launcher"),
    ANDROID_OS_RESOURCE("Applied to Android OS"),
}

enum class WallpaperApplyTarget(val label: String) {
    HOME("Home Screen"),
    LOCK("Lock Screen"),
    BOTH("Home & Lock"),
}

enum class WallpaperCropMode(val label: String) {
    CENTER_CROP("Center Crop (Fill)"),
    TOP_CROP("Top Focus Crop"),
    FIT_CENTER("Fit Inside (Preserve Full)"),
}

enum class WallpaperResolutionCap(val label: String, val maxDimensionPx: Int) {
    ORIGINAL("Original", 4096),
    QHD_1440P("QHD (2560px)", 2560),
    HD_1080P("FHD (1920px)", 1920),
}

@Serializable
data class ThemeApplyComponentSelection(
    val applyWallpaperInLauncher: Boolean = true,
    val applyIconsAndShapes: Boolean = true,
    val applyTypography: Boolean = true,
    val applyColorsAndGlass: Boolean = true,
    val applyGridAndDockLayout: Boolean = true,
    val preserveManualIconOverrides: Boolean = true,
) {
    fun hasAnySelected(): Boolean =
        applyWallpaperInLauncher ||
            applyIconsAndShapes ||
            applyTypography ||
            applyColorsAndGlass ||
            applyGridAndDockLayout
}

@Serializable
data class AppliedComponentRecord(
    val component: ThemeComponentType,
    val sourcePackageId: String,
    val sourceThemeName: String,
    val scope: ComponentApplicationScope,
    val appliedAtEpochMs: Long,
    val detail: String,
)

@Serializable
data class LauncherVisualSnapshot(
    val themePackageId: String? = null,
    val gridConfig: LauncherGridConfig = LauncherGridConfig(),
    val iconMappings: Map<String, String> = emptyMap(),
    val userAccentOverrideHex: String? = null,
    val useDynamicSystemAccent: Boolean = false,
    val reducedEffectsMode: Boolean = false,
)

@Serializable
data class ActiveThemeApplicationState(
    val activeAppliedThemeId: String? = null,
    val activeAppliedThemeName: String? = null,
    val userAccentOverrideHex: String? = null,
    val useDynamicSystemAccent: Boolean = false,
    val reducedEffectsMode: Boolean = false,
    val adaptiveIconBackgroundEnabled: Boolean = true,
    val adaptiveIconBackgroundHex: String = "#1E293B",
    val wallpaperCropMode: WallpaperCropMode = WallpaperCropMode.CENTER_CROP,
    val wallpaperResolutionCap: WallpaperResolutionCap = WallpaperResolutionCap.QHD_1440P,
    val appliedComponents: Map<String, AppliedComponentRecord> = emptyMap(),
    val manualIconOverrides: Map<String, String> = emptyMap(),
    val previousSnapshot: LauncherVisualSnapshot? = null,
    val lastAppliedEpochMs: Long = 0L,
)
