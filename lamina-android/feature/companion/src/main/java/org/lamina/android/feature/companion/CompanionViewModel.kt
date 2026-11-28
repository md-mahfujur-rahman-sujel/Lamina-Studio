package org.lamina.android.feature.companion

import android.content.Context
import android.media.AudioManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.lamina.android.core.database.LaminaPreferencesDataStore
import org.lamina.android.core.database.LauncherRepository
import org.lamina.android.core.database.ThemeRepository
import org.lamina.android.core.model.CompanionNotificationItem
import org.lamina.android.core.model.CompanionPreferences
import org.lamina.android.core.model.ControlCenterTileModel
import org.lamina.android.core.model.InstalledTheme
import org.lamina.android.core.model.LaminaAppSettings
import org.lamina.android.core.model.LauncherGridConfig
import org.lamina.android.core.model.LauncherSlotItem
import org.lamina.android.core.model.PermissionDashboardItem
import org.lamina.android.core.model.QuickSettingsTileDescriptor
import javax.inject.Inject

data class CompanionUiState(
    val controlSnapshot: SystemControlSnapshot = SystemControlSnapshot(),
    val controlTiles: List<ControlCenterTileModel> = emptyList(),
    val companionPrefs: CompanionPreferences = CompanionPreferences(),
    val appSettings: LaminaAppSettings = LaminaAppSettings(),
    val gridConfig: LauncherGridConfig = LauncherGridConfig(),
    val activeTheme: InstalledTheme? = null,
    val listenerConnected: Boolean = false,
    val visibleNotifications: List<CompanionNotificationItem> = emptyList(),
    val allNotificationPackages: List<Pair<String, String>> = emptyList(),
    val permissionItems: List<PermissionDashboardItem> = emptyList(),
    val quickSettingsTiles: List<QuickSettingsTileDescriptor> = emptyList(),
    val statusMessage: String? = null,
)

@HiltViewModel
class CompanionViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val controlBridge: AndroidSystemControlBridge,
    private val notificationStore: NotificationCompanionStore,
    private val permissionsReader: PermissionsDashboardReader,
    private val tileController: QuickSettingsTileController,
    private val preferences: LaminaPreferencesDataStore,
    private val themeRepository: ThemeRepository,
    private val launcherRepository: LauncherRepository,
) : ViewModel() {

    private val systemSnapshotFlow = MutableStateFlow(controlBridge.captureSnapshot())
    private val tilesFlow = MutableStateFlow(tileController.listTileDescriptors())
    private val statusMessageFlow = MutableStateFlow<String?>(null)

    private val basePrefsFlow = combine(
        preferences.companionPreferencesFlow,
        preferences.settingsFlow,
        preferences.launcherGridConfigFlow,
        themeRepository.themesFlow,
        launcherRepository.workspaceFlow,
    ) { compPrefs, appSettings, grid, themes, ws ->
        BaseCompanionBundle(compPrefs, appSettings, grid, themes, ws.pages.sumOf { p ->
            p.items.count { it is LauncherSlotItem.WidgetItem }
        })
    }

    val uiState: StateFlow<CompanionUiState> = combine(
        basePrefsFlow,
        systemSnapshotFlow,
        notificationStore.listenerConnected,
        notificationStore.notifications,
        controlBridge.torchEnabled,
    ) { bundle, snapshot, listenerConnected, notifications, torchOn ->
        val syncedSnap = snapshot.copy(torchEnabled = torchOn)
        val tiles = controlBridge.buildControlTiles(syncedSnap, bundle.appSettings.darkModeOverride)
        val visibleNotifs = NotificationCompanionStore.filterAndRedact(
            items = notifications,
            blockedPackages = bundle.compPrefs.blockedNotificationPackages,
            redactSensitiveText = bundle.compPrefs.privacyRedactionEnabled,
        )
        val distinctPkgs = notifications.map { it.packageName to it.appName }.distinctBy { it.first }.sortedBy { it.second }
        val activeTheme = bundle.themes.firstOrNull { it.isActive } ?: bundle.themes.firstOrNull()
        val permItems = permissionsReader.captureDashboardItems(bundle.boundWidgetsCount)

        CompanionUiState(
            controlSnapshot = syncedSnap,
            controlTiles = tiles,
            companionPrefs = bundle.compPrefs,
            appSettings = bundle.appSettings,
            gridConfig = bundle.grid,
            activeTheme = activeTheme,
            listenerConnected = listenerConnected,
            visibleNotifications = visibleNotifs,
            allNotificationPackages = distinctPkgs,
            permissionItems = permItems,
            quickSettingsTiles = tilesFlow.value,
            statusMessage = statusMessageFlow.value,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = CompanionUiState(),
    )

    fun refreshSystemSignals() {
        systemSnapshotFlow.value = controlBridge.captureSnapshot()
        tilesFlow.value = tileController.listTileDescriptors()
    }

    fun onTileTapped(tileId: String) {
        when (tileId) {
            "wifi" -> if (!controlBridge.openWifiShortcut()) statusMessageFlow.value = "Wi-Fi Settings unavailable."
            "bluetooth" -> if (!controlBridge.openBluetoothShortcut()) statusMessageFlow.value = "Bluetooth Settings unavailable."
            "airplane" -> if (!controlBridge.openAirplaneShortcut()) statusMessageFlow.value = "Airplane Mode Settings unavailable."
            "flashlight" -> {
                val res = controlBridge.toggleFlashlight()
                res.onFailure { statusMessageFlow.value = it.message ?: "Unable to control flashlight." }
                refreshSystemSignals()
            }
            "dnd" -> {
                if (!controlBridge.toggleDoNotDisturb()) {
                    controlBridge.openDndPolicyPermission()
                }
                refreshSystemSignals()
            }
            "rotation" -> {
                if (!controlBridge.toggleAutoRotation()) {
                    controlBridge.openWriteSettingsPermission()
                }
                refreshSystemSignals()
            }
            "battery_saver" -> {
                controlBridge.openBatterySaverShortcut()
                refreshSystemSignals()
            }
            "dark_mode" -> {
                viewModelScope.launch {
                    val next = if (uiState.value.appSettings.darkModeOverride == "dark") "light" else "dark"
                    preferences.setDarkModeOverride(next)
                }
            }
            "screen_cast" -> controlBridge.openCastSettings()
        }
    }

    fun updateBrightness(value0to255: Int) {
        if (!controlBridge.setSystemBrightness(value0to255)) {
            statusMessageFlow.value = "Grant Write Settings permission to adjust Android brightness."
        }
        refreshSystemSignals()
    }

    fun updateMediaVolume(value: Int) {
        controlBridge.setStreamVolume(AudioManager.STREAM_MUSIC, value)
        refreshSystemSignals()
    }

    fun updateRingVolume(value: Int) {
        controlBridge.setStreamVolume(AudioManager.STREAM_RING, value)
        refreshSystemSignals()
    }

    fun setOverlayEnabled(enabled: Boolean) {
        val snap = controlBridge.captureSnapshot()
        if (enabled && !snap.canDrawOverlays) {
            controlBridge.openOverlayPermission()
            statusMessageFlow.value = "Grant Display over other apps first to enable optional floating overlay."
            return
        }
        viewModelScope.launch {
            preferences.updateCompanionPreferences { it.copy(overlayEnabled = enabled) }
            LaminaOverlayService.syncServiceState(context, enabled)
            refreshSystemSignals()
        }
    }

    fun openWriteSettingsScreen() = controlBridge.openWriteSettingsPermission()
    fun openDndPolicyScreen() = controlBridge.openDndPolicyPermission()
    fun openOverlayPermissionScreen() = controlBridge.openOverlayPermission()
    fun openNotificationListenerScreen() = controlBridge.openNotificationListenerSettings()
    fun openDisplaySettingsScreen() = controlBridge.openDisplaySettings()

    fun togglePrivacyRedaction(enabled: Boolean) {
        viewModelScope.launch {
            preferences.updateCompanionPreferences { it.copy(privacyRedactionEnabled = enabled) }
        }
    }

    fun togglePackageFilter(packageName: String) {
        viewModelScope.launch {
            preferences.updateCompanionPreferences { current ->
                val nextSet = if (packageName in current.blockedNotificationPackages) {
                    current.blockedNotificationPackages - packageName
                } else {
                    current.blockedNotificationPackages + packageName
                }
                current.copy(blockedNotificationPackages = nextSet)
            }
        }
    }

    fun dismissCompanionNotification(key: String) {
        if (!notificationStore.dismissNotification(key)) {
            statusMessageFlow.value = "Notification listener unavailable to dismiss notification."
        }
    }

    fun setLockClockStyle(styleWireId: String) {
        viewModelScope.launch {
            preferences.updateCompanionPreferences { it.copy(lockClockStyle = styleWireId) }
        }
    }

    fun toggleChargingTelemetry(enabled: Boolean) {
        viewModelScope.launch {
            preferences.updateCompanionPreferences { it.copy(lockShowChargingTelemetry = enabled) }
        }
    }

    fun setTileComponentEnabled(serviceClassName: String, enabled: Boolean) {
        tileController.setTileEnabled(serviceClassName, enabled)
        tilesFlow.value = tileController.listTileDescriptors()
    }

    fun requestAddQuickSettingsTile(descriptor: QuickSettingsTileDescriptor) {
        tileController.requestAddTileToQuickSettings(descriptor) { msg ->
            statusMessageFlow.value = msg
        }
        tilesFlow.value = tileController.listTileDescriptors()
    }

    fun setWindowBarAppearance(immersive: Boolean, lightStatusBarIcons: Boolean?) {
        viewModelScope.launch {
            preferences.updateLauncherGridConfig(
                uiState.value.gridConfig.copy(
                    windowImmersiveMode = immersive,
                    lightStatusBarIcons = lightStatusBarIcons,
                ),
            )
        }
    }

    fun dismissStatusMessage() {
        statusMessageFlow.value = null
    }
}

private data class BaseCompanionBundle(
    val compPrefs: CompanionPreferences,
    val appSettings: LaminaAppSettings,
    val grid: LauncherGridConfig,
    val themes: List<InstalledTheme>,
    val boundWidgetsCount: Int,
)
