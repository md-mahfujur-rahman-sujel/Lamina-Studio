package org.lamina.android.feature.companion

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import org.lamina.android.core.compatibility.CompatibilityEvaluator
import org.lamina.android.core.database.LaminaPreferencesDataStore
import org.lamina.android.core.database.ThemeRepository
import org.lamina.android.core.model.PermissionDashboardItem
import org.lamina.android.core.model.QuickSettingsTileDescriptor
import org.lamina.android.core.model.RootEnvironmentType
import org.lamina.android.core.themeengine.ThemeApplicationEngine
import org.lamina.android.core.widgetengine.LaminaWidgetHostManager
import javax.inject.Inject
import javax.inject.Singleton

@EntryPoint
@InstallIn(SingletonComponent::class)
interface CompanionServiceEntryPoint {
    fun notificationCompanionStore(): NotificationCompanionStore
    fun preferencesDataStore(): LaminaPreferencesDataStore
    fun themeRepository(): ThemeRepository
    fun themeApplicationEngine(): ThemeApplicationEngine
    fun systemControlBridge(): AndroidSystemControlBridge
}

object PermissionsDashboardEvaluator {

    data class LivePermissionSignals(
        val canDrawOverlays: Boolean,
        val notificationListenerGranted: Boolean,
        val discoveredWidgetProviders: Int,
        val boundWidgetCount: Int,
        val canWriteSystemSettings: Boolean,
        val hasDndPolicyAccess: Boolean,
        val enabledTileCount: Int,
        val totalTileCount: Int,
        val rootEnvironment: RootEnvironmentType,
    )

    fun buildDashboardItems(signals: LivePermissionSignals): List<PermissionDashboardItem> {
        return listOf(
            PermissionDashboardItem(
                id = "perm-overlay",
                title = "Floating Control Center Overlay",
                category = "SYSTEM_ALERT_WINDOW",
                isGranted = signals.canDrawOverlays,
                statusLabel = if (signals.canDrawOverlays) "Granted" else "Not Granted",
                scopeExplanation = "Optional edge trigger for the in-app Control Center. Auto-hides on lock screen & Keyguard, and in-app Control Center works without it.",
                actionLabel = if (signals.canDrawOverlays) "Manage Overlay" else "Grant Overlay",
                canRevokeInApp = signals.canDrawOverlays,
            ),
            PermissionDashboardItem(
                id = "perm-notifications",
                title = "Notification Companion Listener",
                category = "BIND_NOTIFICATION_LISTENER_SERVICE",
                isGranted = signals.notificationListenerGranted,
                statusLabel = if (signals.notificationListenerGranted) "Active & Local-Only" else "Disabled",
                scopeExplanation = "Reads notifications strictly in-memory for companion display & package filtering; never uploads data and clears cache upon revocation. Does not replace SystemUI shade.",
                actionLabel = if (signals.notificationListenerGranted) "Manage Access" else "Grant Notification Access",
                canRevokeInApp = false,
            ),
            PermissionDashboardItem(
                id = "perm-widgets",
                title = "Android AppWidget Host",
                category = "AppWidgetHost / ACTION_APPWIDGET_BIND",
                isGranted = signals.discoveredWidgetProviders > 0,
                statusLabel = "${signals.boundWidgetCount} bound · ${signals.discoveredWidgetProviders} providers",
                scopeExplanation = "Each Android widget uses Android's system-mediated bind confirmation dialog before rendering inside Lamina Launcher.",
                actionLabel = "Host Active",
                canRevokeInApp = false,
            ),
            PermissionDashboardItem(
                id = "perm-wallpaper-write",
                title = "Wallpaper, Brightness & Do Not Disturb",
                category = "SET_WALLPAPER · WRITE_SETTINGS · POLICY",
                isGranted = signals.canWriteSystemSettings && signals.hasDndPolicyAccess,
                statusLabel = when {
                    signals.canWriteSystemSettings && signals.hasDndPolicyAccess -> "All Optional Controls Granted"
                    signals.canWriteSystemSettings -> "Write Settings Granted · DND Needs Access"
                    signals.hasDndPolicyAccess -> "DND Granted · Write Settings Needed"
                    else -> "Wallpaper Ready · Brightness/DND Opt-In"
                },
                scopeExplanation = "WallpaperManager applies Home/Lock wallpapers cleanly. WRITE_SETTINGS enables brightness/auto-rotate sliders; DND policy enables Priority toggle.",
                actionLabel = "Configure System Access",
                canRevokeInApp = false,
            ),
            PermissionDashboardItem(
                id = "perm-qs-tiles",
                title = "Quick Settings Tiles",
                category = "TileService (API 24+ / API 33+ Prompt)",
                isGranted = signals.enabledTileCount > 0,
                statusLabel = "${signals.enabledTileCount}/${signals.totalTileCount} tiles enabled",
                scopeExplanation = "Optional Android Quick Settings shortcuts for Theme Switch, Control Center, Dark Mode, Wallpaper, and Customize. Never silently added.",
                actionLabel = "Manage Tiles Below",
                canRevokeInApp = false,
            ),
            PermissionDashboardItem(
                id = "perm-root-readonly",
                title = "Authorized Root Runtime",
                category = "Phase 4A/4B Explicit Gate",
                isGranted = false,
                statusLabel = "${signals.rootEnvironment.displayName} · per-operation authorization required",
                scopeExplanation = "Root modifications remain strictly opt-in, require signed packages, pre-install backups, and exact firmware checks. System partitions and Keyguard security are never altered.",
                actionLabel = "Manage in Root Studio",
                canRevokeInApp = false,
            ),
        )
    }
}

@Singleton
class QuickSettingsTileController @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val tileRegistry = listOf(
        TileSpec(
            id = "tile_theme_switch",
            className = LaminaThemeSwitcherTileService::class.java.name,
            title = "Lamina Theme",
            subtitle = "Cycle installed theme",
        ),
        TileSpec(
            id = "tile_control_center",
            className = LaminaControlCenterTileService::class.java.name,
            title = "Control Center",
            subtitle = "Open Lamina Control Center",
        ),
        TileSpec(
            id = "tile_dark_mode",
            className = LaminaDarkModeTileService::class.java.name,
            title = "Lamina Dark",
            subtitle = "Toggle Light / Dark surface",
        ),
        TileSpec(
            id = "tile_wallpaper",
            className = LaminaWallpaperProfileTileService::class.java.name,
            title = "Lamina Wallpaper",
            subtitle = "Open Wallpaper profiles",
        ),
        TileSpec(
            id = "tile_customize",
            className = LaminaCustomizeTileService::class.java.name,
            title = "Customize Look",
            subtitle = "Open Lamina Studio",
        ),
    )

    fun listTileDescriptors(): List<QuickSettingsTileDescriptor> {
        val pm = context.packageManager
        return tileRegistry.map { spec ->
            val component = ComponentName(context.packageName, spec.className)
            val state = pm.getComponentEnabledSetting(component)
            val enabled = state != PackageManager.COMPONENT_ENABLED_STATE_DISABLED &&
                state != PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
            QuickSettingsTileDescriptor(
                id = spec.id,
                serviceClassName = spec.className,
                title = spec.title,
                subtitle = spec.subtitle,
                componentEnabled = enabled,
            )
        }
    }

    fun setTileEnabled(serviceClassName: String, enabled: Boolean) {
        val component = ComponentName(context.packageName, serviceClassName)
        val newState = if (enabled) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        }
        runCatching {
            context.packageManager.setComponentEnabledSetting(
                component,
                newState,
                PackageManager.DONT_KILL_APP,
            )
        }
    }

    fun requestAddTileToQuickSettings(
        descriptor: QuickSettingsTileDescriptor,
        onResult: (String) -> Unit,
    ) {
        if (!descriptor.componentEnabled) {
            setTileEnabled(descriptor.serviceClassName, true)
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            onResult("Swipe down Android Quick Settings, tap Edit, and drag \"${descriptor.title}\" into active tiles (Android 12 or lower).")
            return
        }
        val statusBar = context.getSystemService(StatusBarManager::class.java)
        if (statusBar == null) {
            onResult("StatusBarManager unavailable on this build.")
            return
        }
        val component = ComponentName(context.packageName, descriptor.serviceClassName)
        val icon = Icon.createWithResource(context, android.R.drawable.ic_menu_manage)
        runCatching {
            statusBar.requestAddTileService(
                component,
                descriptor.title,
                icon,
                context.mainExecutor,
            ) { resultCode ->
                val msg = when (resultCode) {
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                        "Added \"${descriptor.title}\" to Android Quick Settings."
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                        "\"${descriptor.title}\" is already in Android Quick Settings."
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED ->
                        "User declined adding \"${descriptor.title}\"."
                    else -> "Quick Settings tile request finished (status $resultCode)."
                }
                onResult(msg)
            }
        }.onFailure { ex ->
            onResult("Unable to request tile addition: ${ex.message}")
        }
    }

    private data class TileSpec(
        val id: String,
        val className: String,
        val title: String,
        val subtitle: String,
    )
}

@Singleton
class PermissionsDashboardReader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val systemControlBridge: AndroidSystemControlBridge,
    private val widgetHostManager: LaminaWidgetHostManager,
    private val tileController: QuickSettingsTileController,
    private val compatibilityEvaluator: CompatibilityEvaluator,
) {
    fun captureDashboardItems(boundWidgetCount: Int): List<PermissionDashboardItem> {
        val controlSnap = systemControlBridge.captureSnapshot()
        val notifGranted = NotificationManagerCompat.getEnabledListenerPackages(context)
            .contains(context.packageName)
        val tiles = tileController.listTileDescriptors()
        val compat = compatibilityEvaluator.evaluateDevice()
        return PermissionsDashboardEvaluator.buildDashboardItems(
            PermissionsDashboardEvaluator.LivePermissionSignals(
                canDrawOverlays = Settings.canDrawOverlays(context),
                notificationListenerGranted = notifGranted,
                discoveredWidgetProviders = widgetHostManager.providersFlow.value.size,
                boundWidgetCount = boundWidgetCount,
                canWriteSystemSettings = controlSnap.canWriteSystemSettings,
                hasDndPolicyAccess = controlSnap.hasNotificationPolicyAccess,
                enabledTileCount = tiles.count { it.componentEnabled },
                totalTileCount = tiles.size,
                rootEnvironment = compat.rootEnvironment,
            ),
        )
    }
}
