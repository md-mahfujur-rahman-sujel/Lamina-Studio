package org.lamina.android.core.themeengine

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import org.lamina.android.core.database.LaminaPreferencesDataStore
import org.lamina.android.core.database.LauncherRepository
import org.lamina.android.core.database.ThemeRepository
import org.lamina.android.core.model.ActiveThemeApplicationState
import org.lamina.android.core.model.AppliedComponentRecord
import org.lamina.android.core.model.ComponentApplicationScope
import org.lamina.android.core.model.InstalledTheme
import org.lamina.android.core.model.LauncherAppInfo
import org.lamina.android.core.model.LauncherGridConfig
import org.lamina.android.core.model.LauncherVisualSnapshot
import org.lamina.android.core.model.LauncherWallpaperSource
import org.lamina.android.core.model.LauncherWorkspaceState
import org.lamina.android.core.model.ThemeApplyComponentSelection
import org.lamina.android.core.model.ThemeComponentType
import org.lamina.android.core.model.ThemeLifecycleState
import org.lamina.android.core.model.WallpaperApplyTarget
import org.lamina.android.core.model.WallpaperCropMode
import org.lamina.android.core.model.WallpaperResolutionCap
import javax.inject.Inject
import javax.inject.Singleton

interface ThemeApplicationStore {
    val applicationStateFlow: Flow<ActiveThemeApplicationState>
    val gridConfigFlow: Flow<LauncherGridConfig>
    suspend fun updateApplicationState(
        transform: (ActiveThemeApplicationState) -> ActiveThemeApplicationState,
    ): ActiveThemeApplicationState

    suspend fun updateGridConfig(config: LauncherGridConfig)
}

interface ThemeCatalogGateway {
    val themesFlow: Flow<List<InstalledTheme>>
    suspend fun getTheme(packageId: String): InstalledTheme?
    suspend fun getAllThemesSnapshot(): List<InstalledTheme>
    suspend fun setActiveTheme(packageId: String)
    suspend fun updateTheme(theme: InstalledTheme)
    suspend fun markAndroidResourceApplied(packageId: String, resourceKey: String)
    suspend fun logOperation(category: String, message: String, severity: String)
}

interface LauncherWorkspaceGateway {
    val workspaceFlow: Flow<LauncherWorkspaceState>
    suspend fun getWorkspace(): LauncherWorkspaceState
    suspend fun mutateWorkspace(transform: (LauncherWorkspaceState) -> LauncherWorkspaceState): LauncherWorkspaceState
}

@Singleton
class DataStoreThemeApplicationStore @Inject constructor(
    private val preferences: LaminaPreferencesDataStore,
) : ThemeApplicationStore {
    override val applicationStateFlow: Flow<ActiveThemeApplicationState> = preferences.activeThemeApplicationFlow
    override val gridConfigFlow: Flow<LauncherGridConfig> = preferences.launcherGridConfigFlow

    override suspend fun updateApplicationState(
        transform: (ActiveThemeApplicationState) -> ActiveThemeApplicationState,
    ): ActiveThemeApplicationState = preferences.updateActiveThemeApplication(transform)

    override suspend fun updateGridConfig(config: LauncherGridConfig) = preferences.updateLauncherGridConfig(config)
}

@Singleton
class RepositoryThemeCatalogGateway @Inject constructor(
    private val repository: ThemeRepository,
) : ThemeCatalogGateway {
    override val themesFlow: Flow<List<InstalledTheme>> = repository.themesFlow
    override suspend fun getTheme(packageId: String): InstalledTheme? = repository.getTheme(packageId)
    override suspend fun getAllThemesSnapshot(): List<InstalledTheme> = repository.getAllThemesSnapshot()
    override suspend fun setActiveTheme(packageId: String) = repository.setActiveTheme(packageId)
    override suspend fun updateTheme(theme: InstalledTheme) = repository.updateThemeCustomization(theme)
    override suspend fun markAndroidResourceApplied(packageId: String, resourceKey: String) =
        repository.markAndroidResourceApplied(packageId, resourceKey)

    override suspend fun logOperation(category: String, message: String, severity: String) =
        repository.logOperation(category, message, severity)
}

@Singleton
class RepositoryLauncherWorkspaceGateway @Inject constructor(
    private val repository: LauncherRepository,
) : LauncherWorkspaceGateway {
    override val workspaceFlow: Flow<LauncherWorkspaceState> = repository.workspaceFlow
    override suspend fun getWorkspace(): LauncherWorkspaceState = repository.getWorkspace()
    override suspend fun mutateWorkspace(
        transform: (LauncherWorkspaceState) -> LauncherWorkspaceState,
    ): LauncherWorkspaceState = repository.mutateWorkspace(transform)
}

sealed class ThemeApplicationResult {
    data class Applied(
        val themeName: String,
        val appliedComponents: List<ThemeComponentType>,
        val skippedNotes: List<String>,
    ) : ThemeApplicationResult()

    data class NotFound(val packageId: String) : ThemeApplicationResult()
    data class NothingSelected(val reason: String) : ThemeApplicationResult()
}

/**
 * Coordinates Phase 2B selective theme application, live launcher state updates,
 * Android WallpaperManager writes, rollback snapshots, and persistence.
 */
@Singleton
class ThemeApplicationEngine @Inject constructor(
    private val store: ThemeApplicationStore,
    private val themeCatalog: ThemeCatalogGateway,
    private val workspaceGateway: LauncherWorkspaceGateway,
    private val wallpaperGateway: WallpaperPlatformGateway,
) {
    val applicationStateFlow: Flow<ActiveThemeApplicationState> = store.applicationStateFlow

    suspend fun applyThemeToLauncher(
        packageId: String,
        selection: ThemeApplyComponentSelection,
        discoveredApps: List<LauncherAppInfo>,
    ): ThemeApplicationResult {
        if (!selection.hasAnySelected()) {
            return ThemeApplicationResult.NothingSelected("Select at least one visual component to apply.")
        }
        val theme = themeCatalog.getTheme(packageId)
            ?: return ThemeApplicationResult.NotFound(packageId)

        val validation = ThemeAssetResolver.validatePackageAssets(theme)
        val currentAppState = store.applicationStateFlow.first()
        val currentGrid = store.gridConfigFlow.first()
        val currentWorkspace = workspaceGateway.getWorkspace()

        // Capture rollback snapshot before modifying launcher appearance
        val snapshot = LauncherVisualSnapshot(
            themePackageId = currentAppState.activeAppliedThemeId,
            gridConfig = currentGrid,
            iconMappings = currentWorkspace.iconMappings,
            userAccentOverrideHex = currentAppState.userAccentOverrideHex,
            useDynamicSystemAccent = currentAppState.useDynamicSystemAccent,
            reducedEffectsMode = currentAppState.reducedEffectsMode,
        )

        val now = System.currentTimeMillis()
        val appliedList = mutableListOf<ThemeComponentType>()
        val skippedNotes = mutableListOf<String>()
        val updatedRecords = currentAppState.appliedComponents.toMutableMap()

        themeCatalog.setActiveTheme(packageId)

        var nextGrid = currentGrid

        if (selection.applyWallpaperInLauncher) {
            nextGrid = nextGrid.copy(wallpaperSource = LauncherWallpaperSource.ACTIVE_THEME.name)
            appliedList.add(ThemeComponentType.LAUNCHER_WALLPAPER)
            val wpDetail = when {
                validation.homeWallpaperFile != null -> "Extracted ${validation.homeWallpaperFile.name}"
                theme.isSamplePreset -> "Built-in gradient backdrop"
                else -> "Theme gradient backdrop fallback"
            }
            updatedRecords[ThemeComponentType.LAUNCHER_WALLPAPER.name] = AppliedComponentRecord(
                component = ThemeComponentType.LAUNCHER_WALLPAPER,
                sourcePackageId = theme.packageId,
                sourceThemeName = theme.name,
                scope = ComponentApplicationScope.LAMINA_LAUNCHER,
                appliedAtEpochMs = now,
                detail = wpDetail,
            )
        }

        if (selection.applyGridAndDockLayout) {
            nextGrid = nextGrid.copy(
                gridColumns = theme.launcherConfig.gridColumns.coerceIn(4, 6),
                iconSizeDp = theme.launcherConfig.iconSizePx.coerceIn(42, 68),
                showAppLabels = theme.launcherConfig.showIconLabels,
                dockTranslucentAlpha = theme.surfaceConfig.glassOpacity.coerceIn(0.28f, 0.95f),
            )
            appliedList.add(ThemeComponentType.LAUNCHER_LAYOUT)
            updatedRecords[ThemeComponentType.LAUNCHER_LAYOUT.name] = AppliedComponentRecord(
                component = ThemeComponentType.LAUNCHER_LAYOUT,
                sourcePackageId = theme.packageId,
                sourceThemeName = theme.name,
                scope = ComponentApplicationScope.LAMINA_LAUNCHER,
                appliedAtEpochMs = now,
                detail = "${nextGrid.gridColumns} cols · ${nextGrid.iconSizeDp}dp icons",
            )
        }

        if (selection.applyIconsAndShapes) {
            val mappedIcons = ThemeIconEngine.matchThemeIconsToApps(
                apps = discoveredApps,
                theme = theme,
                existingManualOverrides = currentAppState.manualIconOverrides,
                preserveManualOverrides = selection.preserveManualIconOverrides,
            )
            workspaceGateway.mutateWorkspace { ws ->
                ws.copy(iconMappings = mappedIcons)
            }
            appliedList.add(ThemeComponentType.ICON_MAPPINGS)
            appliedList.add(ThemeComponentType.FOLDER_STYLE)
            val detail = if (theme.isSamplePreset) {
                "Adaptive shape (${theme.iconPackConfig.maskShape}, ${theme.launcherConfig.squircleCurvature}%)"
            } else {
                "${mappedIcons.size} app icon(s) mapped · ${theme.iconPackConfig.maskShape} shape"
            }
            updatedRecords[ThemeComponentType.ICON_MAPPINGS.name] = AppliedComponentRecord(
                component = ThemeComponentType.ICON_MAPPINGS,
                sourcePackageId = theme.packageId,
                sourceThemeName = theme.name,
                scope = ComponentApplicationScope.LAMINA_LAUNCHER,
                appliedAtEpochMs = now,
                detail = detail,
            )
            updatedRecords[ThemeComponentType.FOLDER_STYLE.name] = AppliedComponentRecord(
                component = ThemeComponentType.FOLDER_STYLE,
                sourcePackageId = theme.packageId,
                sourceThemeName = theme.name,
                scope = ComponentApplicationScope.LAMINA_LAUNCHER,
                appliedAtEpochMs = now,
                detail = "Curvature ${theme.launcherConfig.squircleCurvature}%",
            )
        }

        if (selection.applyTypography) {
            appliedList.add(ThemeComponentType.TYPOGRAPHY)
            val detail = if (validation.fontTypefaceSupported && validation.bundledFontFile != null) {
                "Bundled ${validation.bundledFontFile.name} (Lamina UI & Launcher)"
            } else {
                "Android fallback (${theme.fontDescriptor.androidFallbackFamily}) inside Lamina only"
            }
            if (!validation.fontTypefaceSupported && !theme.bundledFontPath.isNullOrBlank()) {
                skippedNotes.add("Bundled font is not renderable TTF/OTF; system family fallback applied inside Lamina.")
            }
            updatedRecords[ThemeComponentType.TYPOGRAPHY.name] = AppliedComponentRecord(
                component = ThemeComponentType.TYPOGRAPHY,
                sourcePackageId = theme.packageId,
                sourceThemeName = theme.name,
                scope = ComponentApplicationScope.LAMINA_LAUNCHER,
                appliedAtEpochMs = now,
                detail = detail,
            )
        }

        if (selection.applyColorsAndGlass) {
            appliedList.add(ThemeComponentType.COLOR_AND_GLASS)
            updatedRecords[ThemeComponentType.COLOR_AND_GLASS.name] = AppliedComponentRecord(
                component = ThemeComponentType.COLOR_AND_GLASS,
                sourcePackageId = theme.packageId,
                sourceThemeName = theme.name,
                scope = ComponentApplicationScope.LAMINA_LAUNCHER,
                appliedAtEpochMs = now,
                detail = "${theme.surfaceConfig.appearance} · ${theme.surfaceConfig.glassPreset} (${theme.surfaceConfig.accentTintHex})",
            )
        }

        if (nextGrid != currentGrid) {
            store.updateGridConfig(nextGrid)
        }

        store.updateApplicationState { state ->
            state.copy(
                activeAppliedThemeId = theme.packageId,
                activeAppliedThemeName = theme.name,
                appliedComponents = updatedRecords,
                previousSnapshot = snapshot,
                lastAppliedEpochMs = now,
            )
        }

        themeCatalog.logOperation(
            category = "theme_applied_launcher",
            message = "Applied ${appliedList.size} component(s) from \"${theme.name}\" to native Lamina Launcher.",
            severity = "ok",
        )

        return ThemeApplicationResult.Applied(
            themeName = theme.name,
            appliedComponents = appliedList,
            skippedNotes = skippedNotes,
        )
    }

    suspend fun applySystemWallpaper(
        theme: InstalledTheme,
        target: WallpaperApplyTarget,
        cropMode: WallpaperCropMode,
        resolutionCap: WallpaperResolutionCap,
    ): WallpaperApplyOutcome {
        val targetFile = when (target) {
            WallpaperApplyTarget.LOCK ->
                ThemeAssetResolver.resolveLockWallpaperFile(theme) ?: ThemeAssetResolver.resolveHomeWallpaperFile(theme)
            WallpaperApplyTarget.HOME, WallpaperApplyTarget.BOTH ->
                ThemeAssetResolver.resolveHomeWallpaperFile(theme)
        }
        val outcome = wallpaperGateway.applyWallpaperFile(
            file = targetFile,
            target = target,
            cropMode = cropMode,
            resolutionCap = resolutionCap,
        )

        when (outcome) {
            is WallpaperApplyOutcome.Applied -> {
                val now = System.currentTimeMillis()
                store.updateApplicationState { state ->
                    val nextMap = state.appliedComponents.toMutableMap()
                    if (target == WallpaperApplyTarget.HOME || target == WallpaperApplyTarget.BOTH) {
                        nextMap[ThemeComponentType.SYSTEM_WALLPAPER_HOME.name] = AppliedComponentRecord(
                            component = ThemeComponentType.SYSTEM_WALLPAPER_HOME,
                            sourcePackageId = theme.packageId,
                            sourceThemeName = theme.name,
                            scope = ComponentApplicationScope.ANDROID_OS_RESOURCE,
                            appliedAtEpochMs = now,
                            detail = "${cropMode.label} · ${resolutionCap.label}",
                        )
                    }
                    if (target == WallpaperApplyTarget.LOCK || target == WallpaperApplyTarget.BOTH) {
                        nextMap[ThemeComponentType.SYSTEM_WALLPAPER_LOCK.name] = AppliedComponentRecord(
                            component = ThemeComponentType.SYSTEM_WALLPAPER_LOCK,
                            sourcePackageId = theme.packageId,
                            sourceThemeName = theme.name,
                            scope = ComponentApplicationScope.ANDROID_OS_RESOURCE,
                            appliedAtEpochMs = now,
                            detail = "${cropMode.label} · ${resolutionCap.label}",
                        )
                    }
                    state.copy(
                        wallpaperCropMode = cropMode,
                        wallpaperResolutionCap = resolutionCap,
                        appliedComponents = nextMap,
                    )
                }

                val resourceKey = when (target) {
                    WallpaperApplyTarget.HOME -> "home_wallpaper"
                    WallpaperApplyTarget.LOCK -> "lock_wallpaper"
                    WallpaperApplyTarget.BOTH -> "home_and_lock_wallpaper"
                }
                themeCatalog.markAndroidResourceApplied(theme.packageId, resourceKey)
            }
            is WallpaperApplyOutcome.BlockedUnsupportedFormat -> {
                themeCatalog.logOperation("wallpaper_blocked", outcome.reason, "warning")
            }
            is WallpaperApplyOutcome.Failed -> {
                themeCatalog.logOperation("wallpaper_failed", outcome.reason, "warning")
            }
        }
        return outcome
    }

    suspend fun resetSystemWallpaper(target: WallpaperApplyTarget): WallpaperApplyOutcome {
        val outcome = wallpaperGateway.clearSystemWallpaper(target)
        if (outcome is WallpaperApplyOutcome.Applied) {
            store.updateApplicationState { state ->
                val nextMap = state.appliedComponents.toMutableMap()
                if (target == WallpaperApplyTarget.HOME || target == WallpaperApplyTarget.BOTH) {
                    nextMap.remove(ThemeComponentType.SYSTEM_WALLPAPER_HOME.name)
                }
                if (target == WallpaperApplyTarget.LOCK || target == WallpaperApplyTarget.BOTH) {
                    nextMap.remove(ThemeComponentType.SYSTEM_WALLPAPER_LOCK.name)
                }
                state.copy(appliedComponents = nextMap)
            }
            // Clear applied-resource markers accurately across themes
            themeCatalog.getAllThemesSnapshot().forEach { t ->
                if (t.androidAppliedResources.isNotEmpty()) {
                    val remaining = t.androidAppliedResources.filterNot { key ->
                        when (target) {
                            WallpaperApplyTarget.HOME -> key == "home_wallpaper"
                            WallpaperApplyTarget.LOCK -> key == "lock_wallpaper"
                            WallpaperApplyTarget.BOTH ->
                                key == "home_wallpaper" || key == "lock_wallpaper" || key == "home_and_lock_wallpaper"
                        }
                    }
                    if (remaining.size != t.androidAppliedResources.size) {
                        val nextLifecycle = if (remaining.isEmpty()) {
                            if (t.isActive) ThemeLifecycleState.ACTIVE_IN_LAMINA else ThemeLifecycleState.INSTALLED
                        } else {
                            ThemeLifecycleState.APPLIED_TO_ANDROID_RESOURCE
                        }
                        themeCatalog.updateTheme(
                            t.copy(
                                androidAppliedResources = remaining,
                                lifecycleState = nextLifecycle,
                            ),
                        )
                    }
                }
            }
            themeCatalog.logOperation("wallpaper_reset", outcome.message, "info")
        } else if (outcome is WallpaperApplyOutcome.Failed) {
            themeCatalog.logOperation("wallpaper_reset_failed", outcome.reason, "warning")
        }
        return outcome
    }

    suspend fun restorePreviousSnapshot(): Boolean {
        val current = store.applicationStateFlow.first()
        val snapshot = current.previousSnapshot ?: return false
        store.updateGridConfig(snapshot.gridConfig)
        workspaceGateway.mutateWorkspace { it.copy(iconMappings = snapshot.iconMappings) }

        val targetThemeId = snapshot.themePackageId
        if (!targetThemeId.isNullOrBlank() && themeCatalog.getTheme(targetThemeId) != null) {
            themeCatalog.setActiveTheme(targetThemeId)
        }

        val restoredThemeName = targetThemeId?.let { themeCatalog.getTheme(it)?.name }
        store.updateApplicationState {
            it.copy(
                activeAppliedThemeId = targetThemeId,
                activeAppliedThemeName = restoredThemeName,
                userAccentOverrideHex = snapshot.userAccentOverrideHex,
                useDynamicSystemAccent = snapshot.useDynamicSystemAccent,
                reducedEffectsMode = snapshot.reducedEffectsMode,
                previousSnapshot = null,
            )
        }
        themeCatalog.logOperation(
            category = "launcher_restored",
            message = "Restored previous Lamina Launcher appearance snapshot (${restoredThemeName ?: "Defaults"}).",
            severity = "info",
        )
        return true
    }

    suspend fun resetToLauncherDefaults() {
        val current = store.applicationStateFlow.first()
        val currentGrid = store.gridConfigFlow.first()
        val currentWorkspace = workspaceGateway.getWorkspace()
        val snapshot = LauncherVisualSnapshot(
            themePackageId = current.activeAppliedThemeId,
            gridConfig = currentGrid,
            iconMappings = currentWorkspace.iconMappings,
            userAccentOverrideHex = current.userAccentOverrideHex,
            useDynamicSystemAccent = current.useDynamicSystemAccent,
            reducedEffectsMode = current.reducedEffectsMode,
        )

        val defaultGrid = LauncherGridConfig()
        store.updateGridConfig(defaultGrid)
        workspaceGateway.mutateWorkspace { it.copy(iconMappings = emptyMap()) }

        store.updateApplicationState { state ->
            state.copy(
                activeAppliedThemeId = null,
                activeAppliedThemeName = null,
                userAccentOverrideHex = null,
                useDynamicSystemAccent = false,
                reducedEffectsMode = false,
                adaptiveIconBackgroundEnabled = true,
                appliedComponents = state.appliedComponents.filterValues {
                    it.scope == ComponentApplicationScope.ANDROID_OS_RESOURCE
                },
                manualIconOverrides = emptyMap(),
                previousSnapshot = snapshot,
            )
        }
        themeCatalog.logOperation(
            category = "launcher_reset_defaults",
            message = "Reset Lamina Launcher visuals, icon overrides, and grid config to defaults (Android OS wallpaper untouched).",
            severity = "info",
        )
    }

    suspend fun setManualIconOverride(componentKey: String, relativeAssetPath: String?) {
        workspaceGateway.mutateWorkspace { ws ->
            val next = ws.iconMappings.toMutableMap()
            if (relativeAssetPath.isNullOrBlank()) next.remove(componentKey) else next[componentKey] = relativeAssetPath
            ws.copy(iconMappings = next)
        }
        store.updateApplicationState { state ->
            val nextOverrides = state.manualIconOverrides.toMutableMap()
            if (relativeAssetPath.isNullOrBlank()) {
                nextOverrides.remove(componentKey)
            } else {
                nextOverrides[componentKey] = relativeAssetPath
            }
            state.copy(manualIconOverrides = nextOverrides)
        }
    }

    suspend fun setAccentOverride(hexOrNull: String?) {
        store.updateApplicationState {
            it.copy(
                userAccentOverrideHex = hexOrNull,
                useDynamicSystemAccent = if (hexOrNull != null) false else it.useDynamicSystemAccent,
            )
        }
    }

    suspend fun setDynamicSystemAccent(enabled: Boolean) {
        store.updateApplicationState {
            it.copy(
                useDynamicSystemAccent = enabled,
                userAccentOverrideHex = if (enabled) null else it.userAccentOverrideHex,
            )
        }
    }

    suspend fun setReducedEffectsMode(enabled: Boolean) {
        store.updateApplicationState { it.copy(reducedEffectsMode = enabled) }
    }

    suspend fun setAdaptiveIconBackground(enabled: Boolean, hex: String? = null) {
        store.updateApplicationState {
            it.copy(
                adaptiveIconBackgroundEnabled = enabled,
                adaptiveIconBackgroundHex = hex ?: it.adaptiveIconBackgroundHex,
            )
        }
    }

    suspend fun setWallpaperOptions(cropMode: WallpaperCropMode, resolutionCap: WallpaperResolutionCap) {
        store.updateApplicationState {
            it.copy(
                wallpaperCropMode = cropMode,
                wallpaperResolutionCap = resolutionCap,
            )
        }
    }
}
