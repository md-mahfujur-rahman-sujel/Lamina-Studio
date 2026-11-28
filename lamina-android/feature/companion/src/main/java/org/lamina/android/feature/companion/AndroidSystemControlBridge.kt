package org.lamina.android.feature.companion

import android.app.Activity
import android.app.NotificationManager
import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.lamina.android.core.model.BatteryTelemetrySnapshot
import org.lamina.android.core.model.ControlCapabilityState
import org.lamina.android.core.model.ControlCenterTileModel
import javax.inject.Inject
import javax.inject.Singleton

data class SystemAudioVolumeState(
    val mediaCurrent: Int = 0,
    val mediaMax: Int = 15,
    val ringCurrent: Int = 0,
    val ringMax: Int = 7,
    val alarmCurrent: Int = 0,
    val alarmMax: Int = 7,
)

data class SystemControlSnapshot(
    val torchSupported: Boolean = false,
    val torchEnabled: Boolean = false,
    val canWriteSystemSettings: Boolean = false,
    val brightness0to255: Int = 128,
    val autoRotationEnabled: Boolean = true,
    val hasNotificationPolicyAccess: Boolean = false,
    val dndEnabled: Boolean = false,
    val batterySaverActive: Boolean = false,
    val osNightModeLabel: String = "System",
    val volumes: SystemAudioVolumeState = SystemAudioVolumeState(),
    val canDrawOverlays: Boolean = false,
    val batteryTelemetry: BatteryTelemetrySnapshot = BatteryTelemetrySnapshot(),
    val aodSupportedNote: String = "Requires Android Display Settings (OEM controlled)",
)

@Singleton
class AndroidSystemControlBridge @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
    private val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager

    private val torchCameraId: String? = resolveTorchCameraId()
    private val _torchEnabled = MutableStateFlow(false)
    val torchEnabled: StateFlow<Boolean> = _torchEnabled.asStateFlow()

    init {
        val manager = cameraManager
        if (torchCameraId != null && manager != null) {
            runCatching {
                manager.registerTorchCallback(
                    object : CameraManager.TorchCallback() {
                        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                            if (cameraId == torchCameraId) {
                                _torchEnabled.value = enabled
                            }
                        }
                    },
                    Handler(Looper.getMainLooper()),
                )
            }
        }
    }

    private fun resolveTorchCameraId(): String? {
        val mgr = cameraManager ?: return null
        return runCatching {
            mgr.cameraIdList.firstOrNull { id ->
                val chars = mgr.getCameraCharacteristics(id)
                val flashAvailable = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val lensFacing = chars.get(CameraCharacteristics.LENS_FACING)
                flashAvailable && lensFacing == CameraCharacteristics.LENS_FACING_BACK
            } ?: mgr.cameraIdList.firstOrNull { id ->
                mgr.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull()
    }

    fun captureSnapshot(): SystemControlSnapshot {
        val canWrite = Settings.System.canWrite(context)
        val brightness = runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
        }.getOrDefault(128).coerceIn(0, 255)
        val autoRotate = runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1) == 1
        }.getOrDefault(true)

        val dndAccess = notificationManager?.isNotificationPolicyAccessGranted == true
        val dndActive = notificationManager?.currentInterruptionFilter?.let {
            it != NotificationManager.INTERRUPTION_FILTER_ALL
        } ?: false

        val volumes = SystemAudioVolumeState(
            mediaCurrent = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0,
            mediaMax = (audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1),
            ringCurrent = audioManager?.getStreamVolume(AudioManager.STREAM_RING) ?: 0,
            ringMax = (audioManager?.getStreamMaxVolume(AudioManager.STREAM_RING) ?: 7).coerceAtLeast(1),
            alarmCurrent = audioManager?.getStreamVolume(AudioManager.STREAM_ALARM) ?: 0,
            alarmMax = (audioManager?.getStreamMaxVolume(AudioManager.STREAM_ALARM) ?: 7).coerceAtLeast(1),
        )

        val nightModeLabel = when (uiModeManager?.nightMode) {
            UiModeManager.MODE_NIGHT_YES -> "OS Dark Active"
            UiModeManager.MODE_NIGHT_NO -> "OS Light Active"
            else -> "OS Auto / Schedule"
        }

        val aodValue = runCatching {
            Settings.Secure.getInt(context.contentResolver, "doze_always_on", -1)
        }.getOrDefault(-1)
        val aodNote = when (aodValue) {
            1 -> "Always-On Display enabled in System Settings (OEM controlled)"
            0 -> "Always-On Display disabled in System Settings"
            else -> "OEM-managed display setting (open Display Settings to configure)"
        }

        return SystemControlSnapshot(
            torchSupported = torchCameraId != null,
            torchEnabled = _torchEnabled.value,
            canWriteSystemSettings = canWrite,
            brightness0to255 = brightness,
            autoRotationEnabled = autoRotate,
            hasNotificationPolicyAccess = dndAccess,
            dndEnabled = dndActive,
            batterySaverActive = powerManager?.isPowerSaveMode == true,
            osNightModeLabel = nightModeLabel,
            volumes = volumes,
            canDrawOverlays = Settings.canDrawOverlays(context),
            batteryTelemetry = readBatteryTelemetry(),
            aodSupportedNote = aodNote,
        )
    }

    fun buildControlTiles(
        snapshot: SystemControlSnapshot,
        laminaDarkModeOverride: String,
    ): List<ControlCenterTileModel> {
        val hasWifiPanel = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        return listOf(
            ControlCenterTileModel(
                id = "wifi",
                title = "Wi-Fi",
                subtitle = if (hasWifiPanel) "Opens System Panel" else "Opens Wi-Fi Settings",
                isActive = false,
                capabilityState = if (hasWifiPanel) {
                    ControlCapabilityState.OPENS_SYSTEM_PANEL
                } else {
                    ControlCapabilityState.OPENS_SETTINGS
                },
                detailNote = "Android restricts background Wi-Fi toggles by apps; launches real OS Wi-Fi panel.",
            ),
            ControlCenterTileModel(
                id = "bluetooth",
                title = "Bluetooth",
                subtitle = "Opens Bluetooth Settings",
                isActive = false,
                capabilityState = ControlCapabilityState.OPENS_SETTINGS,
                detailNote = "Opens Android Bluetooth management screen safely.",
            ),
            ControlCenterTileModel(
                id = "airplane",
                title = "Airplane Mode",
                subtitle = "Protected OS Setting",
                isActive = false,
                capabilityState = ControlCapabilityState.OPENS_SETTINGS,
                detailNote = "Airplane Mode cannot be toggled without system signature privileges; opens Settings.",
            ),
            ControlCenterTileModel(
                id = "flashlight",
                title = "Flashlight",
                subtitle = when {
                    !snapshot.torchSupported -> "No Torch Hardware"
                    snapshot.torchEnabled -> "Torch On"
                    else -> "Torch Off"
                },
                isActive = snapshot.torchEnabled,
                capabilityState = if (snapshot.torchSupported) {
                    ControlCapabilityState.INTERACTIVE_DIRECT
                } else {
                    ControlCapabilityState.UNAVAILABLE_ON_DEVICE
                },
                detailNote = "Direct CameraManager.setTorchMode control.",
            ),
            ControlCenterTileModel(
                id = "dnd",
                title = "Do Not Disturb",
                subtitle = when {
                    !snapshot.hasNotificationPolicyAccess -> "Grant Policy Access"
                    snapshot.dndEnabled -> "Priority Only Active"
                    else -> "All Notifications"
                },
                isActive = snapshot.dndEnabled,
                capabilityState = if (snapshot.hasNotificationPolicyAccess) {
                    ControlCapabilityState.INTERACTIVE_DIRECT
                } else {
                    ControlCapabilityState.REQUIRES_PERMISSION
                },
                detailNote = "Uses NotificationManager when DND Policy access is explicitly granted.",
            ),
            ControlCenterTileModel(
                id = "rotation",
                title = "Auto-Rotate",
                subtitle = when {
                    !snapshot.canWriteSystemSettings -> "Needs Write Settings"
                    snapshot.autoRotationEnabled -> "Auto-Rotate On"
                    else -> "Portrait Locked"
                },
                isActive = snapshot.autoRotationEnabled,
                capabilityState = if (snapshot.canWriteSystemSettings) {
                    ControlCapabilityState.INTERACTIVE_DIRECT
                } else {
                    ControlCapabilityState.REQUIRES_PERMISSION
                },
                detailNote = "Writes Settings.System.ACCELEROMETER_ROTATION when WRITE_SETTINGS is granted.",
            ),
            ControlCenterTileModel(
                id = "battery_saver",
                title = "Battery Saver",
                subtitle = if (snapshot.batterySaverActive) "Active (Opens Settings)" else "Off (Opens Settings)",
                isActive = snapshot.batterySaverActive,
                capabilityState = ControlCapabilityState.OPENS_SETTINGS,
                detailNote = "Reads live PowerManager status; opens Android Battery Saver settings.",
            ),
            ControlCenterTileModel(
                id = "dark_mode",
                title = "Lamina Surface",
                subtitle = "Mode: ${laminaDarkModeOverride.replaceFirstChar { it.uppercase() }}",
                isActive = laminaDarkModeOverride == "dark",
                capabilityState = ControlCapabilityState.INTERACTIVE_DIRECT,
                detailNote = "Switches Lamina Launcher & Companion surface mode (${snapshot.osNightModeLabel} on OS).",
            ),
            ControlCenterTileModel(
                id = "screen_cast",
                title = "Cast & Screen",
                subtitle = "System Cast / Display",
                isActive = false,
                capabilityState = ControlCapabilityState.OPENS_SETTINGS,
                detailNote = "Silent screen recording is disabled; opens Android Cast / Display settings.",
            ),
        )
    }

    fun toggleFlashlight(): Result<Boolean> {
        val camId = torchCameraId ?: return Result.failure(IllegalStateException("No camera flash available on this device."))
        val mgr = cameraManager ?: return Result.failure(IllegalStateException("CameraManager unavailable."))
        val next = !_torchEnabled.value
        return runCatching {
            mgr.setTorchMode(camId, next)
            _torchEnabled.value = next
            next
        }
    }

    fun setStreamVolume(streamType: Int, value: Int): Boolean {
        val mgr = audioManager ?: return false
        val max = mgr.getStreamMaxVolume(streamType).coerceAtLeast(1)
        return runCatching {
            mgr.setStreamVolume(streamType, value.coerceIn(0, max), AudioManager.FLAG_SHOW_UI)
            true
        }.getOrDefault(false)
    }

    fun setSystemBrightness(value0to255: Int): Boolean {
        if (!Settings.System.canWrite(context)) return false
        return runCatching {
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
            )
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS,
                value0to255.coerceIn(8, 255),
            )
            true
        }.getOrDefault(false)
    }

    fun toggleAutoRotation(): Boolean {
        if (!Settings.System.canWrite(context)) return false
        val current = Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1) == 1
        return runCatching {
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.ACCELEROMETER_ROTATION,
                if (current) 0 else 1,
            )
            true
        }.getOrDefault(false)
    }

    fun toggleDoNotDisturb(): Boolean {
        val mgr = notificationManager ?: return false
        if (!mgr.isNotificationPolicyAccessGranted) return false
        val active = mgr.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
        return runCatching {
            mgr.setInterruptionFilter(
                if (active) NotificationManager.INTERRUPTION_FILTER_ALL else NotificationManager.INTERRUPTION_FILTER_PRIORITY,
            )
            true
        }.getOrDefault(false)
    }

    fun readBatteryTelemetry(): BatteryTelemetrySnapshot {
        val intent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull() ?: return BatteryTelemetrySnapshot()

        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val pct = if (level >= 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else 100
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val source = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> "AC Adapter"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            else -> if (isCharging) "Charging" else "Battery"
        }
        val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 250)
        val health = when (intent.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_GOOD)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Warm"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            else -> "Nominal"
        }
        return BatteryTelemetrySnapshot(
            levelPercent = pct,
            isCharging = isCharging,
            chargingSource = source,
            temperatureCelsius = tempTenths / 10f,
            healthLabel = health,
        )
    }

    fun launchSettingsIntent(action: String, includePackageUri: Boolean = false): Boolean {
        val intent = Intent(action).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (includePackageUri) {
                data = Uri.parse("package:${context.packageName}")
            }
        }
        val canResolve = intent.resolveActivity(context.packageManager) != null
        if (!canResolve) return false
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun openWifiShortcut(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            launchSettingsIntent(Settings.Panel.ACTION_WIFI) ||
                launchSettingsIntent(Settings.ACTION_WIFI_SETTINGS)
        } else {
            launchSettingsIntent(Settings.ACTION_WIFI_SETTINGS)
        }
    }

    fun openBluetoothShortcut(): Boolean = launchSettingsIntent(Settings.ACTION_BLUETOOTH_SETTINGS)
    fun openAirplaneShortcut(): Boolean = launchSettingsIntent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
    fun openBatterySaverShortcut(): Boolean = launchSettingsIntent(Settings.ACTION_BATTERY_SAVER_SETTINGS)
    fun openDisplaySettings(): Boolean = launchSettingsIntent(Settings.ACTION_DISPLAY_SETTINGS)
    fun openCastSettings(): Boolean = launchSettingsIntent(Settings.ACTION_CAST_SETTINGS) || openDisplaySettings()
    fun openWriteSettingsPermission(): Boolean = launchSettingsIntent(Settings.ACTION_MANAGE_WRITE_SETTINGS, includePackageUri = true)
    fun openDndPolicyPermission(): Boolean = launchSettingsIntent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
    fun openOverlayPermission(): Boolean = launchSettingsIntent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, includePackageUri = true)
    fun openNotificationListenerSettings(): Boolean = launchSettingsIntent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)

    companion object {
        fun applyWindowSystemBarAppearance(
            activity: Activity,
            immersiveBars: Boolean,
            lightBarIcons: Boolean,
        ) {
            val window = activity.window
            WindowCompat.setDecorFitsSystemWindows(window, false)
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.isAppearanceLightStatusBars = lightBarIcons
            controller.isAppearanceLightNavigationBars = lightBarIcons
            if (immersiveBars) {
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.statusBars())
            } else {
                controller.show(WindowInsetsCompat.Type.statusBars())
            }
        }
    }
}
