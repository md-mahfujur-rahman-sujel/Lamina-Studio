package org.lamina.android.feature.companion

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

const val EXTRA_LAMINA_ROUTE = "lamina_route"

abstract class BaseLaminaTileService : TileService() {
    protected val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    protected fun entryPoint(): CompanionServiceEntryPoint =
        EntryPointAccessors.fromApplication(applicationContext, CompanionServiceEntryPoint::class.java)

    protected fun openLaminaRoute(route: String) {
        val intent = Intent().apply {
            component = ComponentName(packageName, "org.lamina.android.MainActivity")
            putExtra(EXTRA_LAMINA_ROUTE, route)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pending = PendingIntent.getActivity(
                    this,
                    route.hashCode(),
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                startActivityAndCollapse(pending)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }
}

class LaminaThemeSwitcherTileService : BaseLaminaTileService() {
    override fun onStartListening() {
        super.onStartListening()
        serviceScope.launch {
            val ep = entryPoint()
            val appState = ep.themeApplicationEngine().applicationStateFlow.first()
            qsTile?.apply {
                state = if (appState.activeAppliedThemeName != null) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
                label = "Lamina Theme"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    subtitle = appState.activeAppliedThemeName ?: "Default"
                }
                updateTile()
            }
        }
    }

    override fun onClick() {
        super.onClick()
        serviceScope.launch {
            val ep = entryPoint()
            val themes = ep.themeRepository().getAllThemesSnapshot()
            if (themes.size <= 1) {
                openLaminaRoute("library")
                return@launch
            }
            val currentId = ep.themeApplicationEngine().applicationStateFlow.first().activeAppliedThemeId
            val currentIdx = themes.indexOfFirst { it.packageId == currentId }
            val nextTheme = themes[(currentIdx + 1) % themes.size]
            ep.themeRepository().setActiveTheme(nextTheme.packageId)
            ep.themeApplicationEngine().applyThemeToLauncher(
                packageId = nextTheme.packageId,
                selection = org.lamina.android.core.model.ThemeApplyComponentSelection(),
                discoveredApps = emptyList(),
            )
            qsTile?.apply {
                state = Tile.STATE_ACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    subtitle = nextTheme.name
                }
                updateTile()
            }
        }
    }
}

class LaminaControlCenterTileService : BaseLaminaTileService() {
    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = "Lamina Control"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = "Open Panel"
            }
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        openLaminaRoute("control_center")
    }
}

class LaminaDarkModeTileService : BaseLaminaTileService() {
    override fun onStartListening() {
        super.onStartListening()
        serviceScope.launch {
            val mode = entryPoint().preferencesDataStore().settingsFlow.first().darkModeOverride
            qsTile?.apply {
                state = if (mode == "dark") Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
                label = "Lamina Dark"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    subtitle = mode.replaceFirstChar { it.uppercase() }
                }
                updateTile()
            }
        }
    }

    override fun onClick() {
        super.onClick()
        serviceScope.launch {
            val prefs = entryPoint().preferencesDataStore()
            val current = prefs.settingsFlow.first().darkModeOverride
            val next = if (current == "dark") "light" else "dark"
            prefs.setDarkModeOverride(next)
            qsTile?.apply {
                state = if (next == "dark") Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    subtitle = next.replaceFirstChar { it.uppercase() }
                }
                updateTile()
            }
        }
    }
}

class LaminaWallpaperProfileTileService : BaseLaminaTileService() {
    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = "Wallpaper Look"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = "Profiles"
            }
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        openLaminaRoute("wallpapers")
    }
}

class LaminaCustomizeTileService : BaseLaminaTileService() {
    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = "Lamina Studio"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = "Customize"
            }
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        openLaminaRoute("studio")
    }
}
