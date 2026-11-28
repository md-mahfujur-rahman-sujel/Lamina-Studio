package org.lamina.android.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Discovered launchable Android application entry.
 */
data class LauncherAppInfo(
    val packageName: String,
    val activityName: String,
    val label: String,
    val category: String,
    val isSystemApp: Boolean,
    val isEnabled: Boolean = true,
    val isAvailable: Boolean = true,
    val lastUpdatedEpochMs: Long = 0L,
) {
    val componentKey: String
        get() = "$packageName/$activityName"
}

enum class LauncherDrawerSortOrder(val label: String) {
    ALPHABETICAL("A–Z"),
    RECENTLY_USED("Recently Used"),
    CATEGORY("Category"),
    FAVORITES("Favorites"),
}

enum class LauncherGestureAction(val label: String) {
    NONE("Disabled"),
    OPEN_APP_DRAWER("Open App Drawer"),
    FOCUS_DRAWER_SEARCH("Search Apps"),
    TOGGLE_EDIT_MODE("Toggle Edit Layout"),
    OPEN_LAUNCHER_SETTINGS("Launcher Settings"),
    OPEN_LAMINA_STUDIO("Open Lamina Studio"),
    JUMP_FIRST_PAGE("Return to Page 1"),
    OPEN_WIDGET_PICKER("Add Android Widget"),
    OPEN_CONTROL_CENTER("Open Control Center"),
    OPEN_NOTIFICATIONS_COMPANION("Notification Companion"),
    TOGGLE_IMMERSIVE_BARS("Toggle Window Bar Contrast"),
}

enum class LauncherWallpaperSource(val label: String) {
    ACTIVE_THEME("Active Lamina Theme"),
    SYSTEM_WALLPAPER("Android System Wallpaper"),
}

@Serializable
data class LauncherGesturePreferences(
    val swipeUpAction: String = LauncherGestureAction.OPEN_APP_DRAWER.name,
    val swipeDownAction: String = LauncherGestureAction.FOCUS_DRAWER_SEARCH.name,
    val doubleTapAction: String = LauncherGestureAction.TOGGLE_EDIT_MODE.name,
    val longPressEmptyAction: String = LauncherGestureAction.TOGGLE_EDIT_MODE.name,
) {
    fun resolveSwipeUp(): LauncherGestureAction = parseGestureAction(swipeUpAction, LauncherGestureAction.OPEN_APP_DRAWER)
    fun resolveSwipeDown(): LauncherGestureAction = parseGestureAction(swipeDownAction, LauncherGestureAction.FOCUS_DRAWER_SEARCH)
    fun resolveDoubleTap(): LauncherGestureAction = parseGestureAction(doubleTapAction, LauncherGestureAction.TOGGLE_EDIT_MODE)
    fun resolveLongPressEmpty(): LauncherGestureAction = parseGestureAction(longPressEmptyAction, LauncherGestureAction.TOGGLE_EDIT_MODE)

    private fun parseGestureAction(raw: String, fallback: LauncherGestureAction): LauncherGestureAction =
        LauncherGestureAction.entries.firstOrNull { it.name == raw } ?: fallback
}

@Serializable
data class LauncherGridConfig(
    val gridColumns: Int = 4,
    val gridRows: Int = 5,
    val iconSizeDp: Int = 54,
    val showAppLabels: Boolean = true,
    val dockSlotCount: Int = 4,
    val dockIconSizeDp: Int = 52,
    val dockSpacingDp: Int = 12,
    val dockTranslucentAlpha: Float = 0.74f,
    val drawerSortOrder: String = LauncherDrawerSortOrder.ALPHABETICAL.name,
    val wallpaperSource: String = LauncherWallpaperSource.ACTIVE_THEME.name,
    val widgetSpacingDp: Int = 8,
    val motionPreset: String = "theme-default",
    val windowImmersiveMode: Boolean = false,
    val lightStatusBarIcons: Boolean? = null,
) {
    fun resolveSortOrder(): LauncherDrawerSortOrder =
        LauncherDrawerSortOrder.entries.firstOrNull { it.name == drawerSortOrder }
            ?: LauncherDrawerSortOrder.ALPHABETICAL

    fun resolveWallpaperSource(): LauncherWallpaperSource =
        LauncherWallpaperSource.entries.firstOrNull { it.name == wallpaperSource }
            ?: LauncherWallpaperSource.ACTIVE_THEME
}

@Serializable
sealed interface LauncherSlotItem {
    val itemId: String

    @Serializable
    @SerialName("app")
    data class AppShortcut(
        override val itemId: String,
        val packageName: String,
        val activityName: String,
        val cachedLabel: String,
    ) : LauncherSlotItem {
        val componentKey: String
            get() = "$packageName/$activityName"
    }

    @Serializable
    @SerialName("folder")
    data class Folder(
        override val itemId: String,
        val title: String,
        val apps: List<AppShortcut> = emptyList(),
    ) : LauncherSlotItem

    @Serializable
    @SerialName("widget")
    data class WidgetItem(
        override val itemId: String,
        val appWidgetId: Int,
        val providerPackage: String,
        val providerClass: String,
        val label: String,
        val colSpan: Int = 2,
        val rowSpan: Int = 2,
        val minColSpan: Int = 1,
        val minRowSpan: Int = 1,
        val maxColSpan: Int = 4,
        val maxRowSpan: Int = 4,
        val resizableHorizontal: Boolean = true,
        val resizableVertical: Boolean = true,
        val backgroundTintEnabled: Boolean = true,
        val spacingDp: Int = 6,
    ) : LauncherSlotItem
}

@Serializable
data class LauncherPageSpec(
    val pageId: String,
    val items: List<LauncherSlotItem> = emptyList(),
)

@Serializable
data class LauncherWorkspaceState(
    val pages: List<LauncherPageSpec> = listOf(LauncherPageSpec("page-0")),
    val dockItems: List<LauncherSlotItem.AppShortcut> = emptyList(),
    val iconMappings: Map<String, String> = emptyMap(),
    val favoriteComponentKeys: List<String> = emptyList(),
    val recentLaunchEpochs: Map<String, Long> = emptyMap(),
    val initializedFromDiscovery: Boolean = false,
)

data class DefaultHomeRoleStatus(
    val isDefaultHome: Boolean,
    val currentDefaultPackage: String?,
    val supportsRoleManager: Boolean,
    val statusNote: String,
)
