package org.lamina.android.core.database

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.lamina.android.core.model.ActiveThemeApplicationState
import org.lamina.android.core.model.CompanionPreferences
import org.lamina.android.core.model.LaminaAppSettings
import org.lamina.android.core.model.LauncherDrawerSortOrder
import org.lamina.android.core.model.LauncherGestureAction
import org.lamina.android.core.model.LauncherGesturePreferences
import org.lamina.android.core.model.LauncherGridConfig
import org.lamina.android.core.model.LauncherWallpaperSource
import javax.inject.Inject
import javax.inject.Singleton

private val Context.laminaDataStore: DataStore<Preferences> by preferencesDataStore(name = "lamina_settings")

@Singleton
class LaminaPreferencesDataStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private object Keys {
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val DARK_MODE_OVERRIDE = stringPreferencesKey("dark_mode_override")
        val REDUCED_TRANSPARENCY = booleanPreferencesKey("reduced_transparency")
        val REDUCED_MOTION = booleanPreferencesKey("reduced_motion")
        val AUTO_VERIFY_SHA256 = booleanPreferencesKey("auto_verify_sha256")

        // Launcher grid, dock, drawer, widget spacing & motion settings
        val LAUNCHER_GRID_COLUMNS = intPreferencesKey("launcher_grid_columns")
        val LAUNCHER_GRID_ROWS = intPreferencesKey("launcher_grid_rows")
        val LAUNCHER_ICON_SIZE_DP = intPreferencesKey("launcher_icon_size_dp")
        val LAUNCHER_SHOW_LABELS = booleanPreferencesKey("launcher_show_labels")
        val LAUNCHER_DOCK_COUNT = intPreferencesKey("launcher_dock_count")
        val LAUNCHER_DOCK_ICON_SIZE_DP = intPreferencesKey("launcher_dock_icon_size_dp")
        val LAUNCHER_DOCK_SPACING_DP = intPreferencesKey("launcher_dock_spacing_dp")
        val LAUNCHER_DOCK_ALPHA = floatPreferencesKey("launcher_dock_alpha")
        val LAUNCHER_DRAWER_SORT = stringPreferencesKey("launcher_drawer_sort")
        val LAUNCHER_WALLPAPER_SOURCE = stringPreferencesKey("launcher_wallpaper_source")
        val LAUNCHER_WIDGET_SPACING_DP = intPreferencesKey("launcher_widget_spacing_dp")
        val LAUNCHER_MOTION_PRESET = stringPreferencesKey("launcher_motion_preset")
        val LAUNCHER_WINDOW_IMMERSIVE = booleanPreferencesKey("launcher_window_immersive")
        val LAUNCHER_LIGHT_STATUS_ICONS = stringPreferencesKey("launcher_light_status_icons")

        // Launcher gesture preferences
        val GESTURE_SWIPE_UP = stringPreferencesKey("gesture_swipe_up")
        val GESTURE_SWIPE_DOWN = stringPreferencesKey("gesture_swipe_down")
        val GESTURE_DOUBLE_TAP = stringPreferencesKey("gesture_double_tap")
        val GESTURE_LONG_PRESS_EMPTY = stringPreferencesKey("gesture_long_press_empty")

        // Phase 2B applied theme state & snapshot
        val ACTIVE_THEME_APPLICATION_JSON = stringPreferencesKey("active_theme_application_state_json")

        // Phase 3 companion preferences
        val COMPANION_PREFERENCES_JSON = stringPreferencesKey("companion_preferences_json")
    }

    val settingsFlow: Flow<LaminaAppSettings> = context.laminaDataStore.data.map { prefs ->
        LaminaAppSettings(
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            darkModeOverride = prefs[Keys.DARK_MODE_OVERRIDE] ?: "system",
            reducedTransparency = prefs[Keys.REDUCED_TRANSPARENCY] ?: false,
            reducedMotion = prefs[Keys.REDUCED_MOTION] ?: false,
            autoVerifySha256OnPreview = prefs[Keys.AUTO_VERIFY_SHA256] ?: true,
        )
    }

    val launcherGridConfigFlow: Flow<LauncherGridConfig> = context.laminaDataStore.data.map { prefs ->
        val lightIconsRaw = prefs[Keys.LAUNCHER_LIGHT_STATUS_ICONS]
        val lightIcons = when (lightIconsRaw) {
            "true" -> true
            "false" -> false
            else -> null
        }
        LauncherGridConfig(
            gridColumns = (prefs[Keys.LAUNCHER_GRID_COLUMNS] ?: 4).coerceIn(4, 6),
            gridRows = (prefs[Keys.LAUNCHER_GRID_ROWS] ?: 5).coerceIn(4, 7),
            iconSizeDp = (prefs[Keys.LAUNCHER_ICON_SIZE_DP] ?: 54).coerceIn(42, 68),
            showAppLabels = prefs[Keys.LAUNCHER_SHOW_LABELS] ?: true,
            dockSlotCount = (prefs[Keys.LAUNCHER_DOCK_COUNT] ?: 4).coerceIn(3, 6),
            dockIconSizeDp = (prefs[Keys.LAUNCHER_DOCK_ICON_SIZE_DP] ?: 52).coerceIn(40, 64),
            dockSpacingDp = (prefs[Keys.LAUNCHER_DOCK_SPACING_DP] ?: 12).coerceIn(4, 24),
            dockTranslucentAlpha = (prefs[Keys.LAUNCHER_DOCK_ALPHA] ?: 0.74f).coerceIn(0.25f, 0.96f),
            drawerSortOrder = prefs[Keys.LAUNCHER_DRAWER_SORT] ?: LauncherDrawerSortOrder.ALPHABETICAL.name,
            wallpaperSource = prefs[Keys.LAUNCHER_WALLPAPER_SOURCE] ?: LauncherWallpaperSource.ACTIVE_THEME.name,
            widgetSpacingDp = (prefs[Keys.LAUNCHER_WIDGET_SPACING_DP] ?: 8).coerceIn(2, 20),
            motionPreset = prefs[Keys.LAUNCHER_MOTION_PRESET] ?: "theme-default",
            windowImmersiveMode = prefs[Keys.LAUNCHER_WINDOW_IMMERSIVE] ?: false,
            lightStatusBarIcons = lightIcons,
        )
    }

    val launcherGesturesFlow: Flow<LauncherGesturePreferences> = context.laminaDataStore.data.map { prefs ->
        LauncherGesturePreferences(
            swipeUpAction = prefs[Keys.GESTURE_SWIPE_UP] ?: LauncherGestureAction.OPEN_APP_DRAWER.name,
            swipeDownAction = prefs[Keys.GESTURE_SWIPE_DOWN] ?: LauncherGestureAction.FOCUS_DRAWER_SEARCH.name,
            doubleTapAction = prefs[Keys.GESTURE_DOUBLE_TAP] ?: LauncherGestureAction.TOGGLE_EDIT_MODE.name,
            longPressEmptyAction = prefs[Keys.GESTURE_LONG_PRESS_EMPTY] ?: LauncherGestureAction.TOGGLE_EDIT_MODE.name,
        )
    }

    val activeThemeApplicationFlow: Flow<ActiveThemeApplicationState> = context.laminaDataStore.data.map { prefs ->
        val raw = prefs[Keys.ACTIVE_THEME_APPLICATION_JSON]
        if (raw.isNullOrBlank()) {
            ActiveThemeApplicationState()
        } else {
            runCatching { json.decodeFromString<ActiveThemeApplicationState>(raw) }
                .getOrElse { ActiveThemeApplicationState() }
        }
    }

    val companionPreferencesFlow: Flow<CompanionPreferences> = context.laminaDataStore.data.map { prefs ->
        val raw = prefs[Keys.COMPANION_PREFERENCES_JSON]
        if (raw.isNullOrBlank()) {
            CompanionPreferences()
        } else {
            runCatching { json.decodeFromString<CompanionPreferences>(raw) }
                .getOrElse { CompanionPreferences() }
        }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.laminaDataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setDarkModeOverride(mode: String) {
        context.laminaDataStore.edit { it[Keys.DARK_MODE_OVERRIDE] = mode }
    }

    suspend fun setReducedTransparency(enabled: Boolean) {
        context.laminaDataStore.edit { it[Keys.REDUCED_TRANSPARENCY] = enabled }
    }

    suspend fun setReducedMotion(enabled: Boolean) {
        context.laminaDataStore.edit { it[Keys.REDUCED_MOTION] = enabled }
    }

    suspend fun setAutoVerifySha256(enabled: Boolean) {
        context.laminaDataStore.edit { it[Keys.AUTO_VERIFY_SHA256] = enabled }
    }

    suspend fun updateLauncherGridConfig(config: LauncherGridConfig) {
        context.laminaDataStore.edit { prefs ->
            prefs[Keys.LAUNCHER_GRID_COLUMNS] = config.gridColumns.coerceIn(4, 6)
            prefs[Keys.LAUNCHER_GRID_ROWS] = config.gridRows.coerceIn(4, 7)
            prefs[Keys.LAUNCHER_ICON_SIZE_DP] = config.iconSizeDp.coerceIn(42, 68)
            prefs[Keys.LAUNCHER_SHOW_LABELS] = config.showAppLabels
            prefs[Keys.LAUNCHER_DOCK_COUNT] = config.dockSlotCount.coerceIn(3, 6)
            prefs[Keys.LAUNCHER_DOCK_ICON_SIZE_DP] = config.dockIconSizeDp.coerceIn(40, 64)
            prefs[Keys.LAUNCHER_DOCK_SPACING_DP] = config.dockSpacingDp.coerceIn(4, 24)
            prefs[Keys.LAUNCHER_DOCK_ALPHA] = config.dockTranslucentAlpha.coerceIn(0.25f, 0.96f)
            prefs[Keys.LAUNCHER_DRAWER_SORT] = config.drawerSortOrder
            prefs[Keys.LAUNCHER_WALLPAPER_SOURCE] = config.wallpaperSource
            prefs[Keys.LAUNCHER_WIDGET_SPACING_DP] = config.widgetSpacingDp.coerceIn(2, 20)
            prefs[Keys.LAUNCHER_MOTION_PRESET] = config.motionPreset
            prefs[Keys.LAUNCHER_WINDOW_IMMERSIVE] = config.windowImmersiveMode
            prefs[Keys.LAUNCHER_LIGHT_STATUS_ICONS] = when (config.lightStatusBarIcons) {
                true -> "true"
                false -> "false"
                null -> "auto"
            }
        }
    }

    suspend fun updateLauncherGestures(gestures: LauncherGesturePreferences) {
        context.laminaDataStore.edit { prefs ->
            prefs[Keys.GESTURE_SWIPE_UP] = gestures.swipeUpAction
            prefs[Keys.GESTURE_SWIPE_DOWN] = gestures.swipeDownAction
            prefs[Keys.GESTURE_DOUBLE_TAP] = gestures.doubleTapAction
            prefs[Keys.GESTURE_LONG_PRESS_EMPTY] = gestures.longPressEmptyAction
        }
    }

    suspend fun saveActiveThemeApplication(state: ActiveThemeApplicationState) {
        context.laminaDataStore.edit { prefs ->
            prefs[Keys.ACTIVE_THEME_APPLICATION_JSON] = json.encodeToString(state)
        }
    }

    suspend fun updateActiveThemeApplication(
        transform: (ActiveThemeApplicationState) -> ActiveThemeApplicationState,
    ): ActiveThemeApplicationState {
        var result = ActiveThemeApplicationState()
        context.laminaDataStore.edit { prefs ->
            val current = prefs[Keys.ACTIVE_THEME_APPLICATION_JSON]?.let { raw ->
                runCatching { json.decodeFromString<ActiveThemeApplicationState>(raw) }.getOrNull()
            } ?: ActiveThemeApplicationState()
            result = transform(current)
            prefs[Keys.ACTIVE_THEME_APPLICATION_JSON] = json.encodeToString(result)
        }
        return result
    }

    suspend fun updateCompanionPreferences(
        transform: (CompanionPreferences) -> CompanionPreferences,
    ): CompanionPreferences {
        var result = CompanionPreferences()
        context.laminaDataStore.edit { prefs ->
            val current = prefs[Keys.COMPANION_PREFERENCES_JSON]?.let { raw ->
                runCatching { json.decodeFromString<CompanionPreferences>(raw) }.getOrNull()
            } ?: CompanionPreferences()
            result = transform(current)
            prefs[Keys.COMPANION_PREFERENCES_JSON] = json.encodeToString(result)
        }
        return result
    }
}
