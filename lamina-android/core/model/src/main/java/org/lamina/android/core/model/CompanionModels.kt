package org.lamina.android.core.model

import kotlinx.serialization.Serializable

enum class ControlCapabilityState(val badge: String) {
    INTERACTIVE_DIRECT("Direct API"),
    OPENS_SYSTEM_PANEL("System Panel"),
    OPENS_SETTINGS("Settings Shortcut"),
    REQUIRES_PERMISSION("Permission Needed"),
    UNAVAILABLE_ON_DEVICE("Unavailable"),
}

data class ControlCenterTileModel(
    val id: String,
    val title: String,
    val subtitle: String,
    val isActive: Boolean,
    val capabilityState: ControlCapabilityState,
    val detailNote: String,
    val valueFloat: Float? = null,
)

data class CompanionNotificationItem(
    val key: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val postTimeMs: Long,
    val isOngoing: Boolean,
    val isClearable: Boolean,
    val category: String,
)

enum class LockClockStyleOption(val wireId: String, val label: String) {
    CLASSIC_STACK("classic-stack", "Classic Stack"),
    EDITORIAL_SERIF("editorial-serif", "Editorial Serif"),
    COMPACT_INLINE("compact-inline", "Glass Pill"),
    DUAL_TONE("dual-tone", "Dual Tone"),
}

@Serializable
data class CompanionPreferences(
    val overlayEnabled: Boolean = false,
    val overlayEdgeRight: Boolean = true,
    val overlayAutoHideOnKeyguard: Boolean = true,
    val notificationCompanionEnabled: Boolean = true,
    val privacyRedactionEnabled: Boolean = true,
    val blockedNotificationPackages: Set<String> = emptySet(),
    val lockClockStyle: String = LockClockStyleOption.CLASSIC_STACK.wireId,
    val lockShowChargingTelemetry: Boolean = true,
    val launcherImmersiveBars: Boolean = false,
    val launcherLightStatusBarIcons: Boolean? = null,
    val pinnedShortcutKeys: List<String> = emptyList(),
)

data class BatteryTelemetrySnapshot(
    val levelPercent: Int = 100,
    val isCharging: Boolean = false,
    val chargingSource: String = "Battery",
    val temperatureCelsius: Float = 25.0f,
    val healthLabel: String = "Good",
)

data class QuickSettingsTileDescriptor(
    val id: String,
    val serviceClassName: String,
    val title: String,
    val subtitle: String,
    val componentEnabled: Boolean,
)

data class PermissionDashboardItem(
    val id: String,
    val title: String,
    val category: String,
    val isGranted: Boolean,
    val statusLabel: String,
    val scopeExplanation: String,
    val actionLabel: String,
    val canRevokeInApp: Boolean = false,
)
