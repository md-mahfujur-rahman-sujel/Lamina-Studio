package org.lamina.android.feature.companion

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.lamina.android.core.designsystem.AmberWarning
import org.lamina.android.core.designsystem.CrimsonDanger
import org.lamina.android.core.designsystem.EmeraldSuccess
import org.lamina.android.core.designsystem.LaminaGlassCard
import org.lamina.android.core.designsystem.LaminaInfoBanner
import org.lamina.android.core.designsystem.LaminaStatusPill
import org.lamina.android.core.designsystem.LaminaTopBar
import org.lamina.android.core.designsystem.rememberLaminaVisualTokens
import org.lamina.android.core.model.ControlCapabilityState
import org.lamina.android.core.model.ControlCenterTileModel
import org.lamina.android.core.model.LockClockStyleOption
import kotlin.math.roundToInt

@Composable
private fun RefreshCompanionSignalsOnResume(onRefresh: () -> Unit) {
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) onRefresh()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
}

// 1. Control Center Screen
@Composable
fun ControlCenterScreen(
    viewModel: CompanionViewModel,
    onBack: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenLockCompanion: () -> Unit,
    onOpenPermissions: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    RefreshCompanionSignalsOnResume { viewModel.refreshSystemSignals() }

    var showOverlayDisclosure by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        LaminaTopBar(
            title = "Control Center Companion",
            onBack = onBack,
            actions = {
                TextButton(onClick = onOpenPermissions) { Text("Permissions") }
            },
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                LaminaInfoBanner(
                    title = "In-App System Companion",
                    body = "Controls use real Android AudioManager, CameraManager, Settings Panels, and Notification Policy APIs. Protected toggles open Android Settings rather than simulating success. Never replaces SystemUI Quick Settings.",
                )
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onOpenNotifications, modifier = Modifier.weight(1f)) {
                        Text("Notifications")
                    }
                    OutlinedButton(onClick = onOpenLockCompanion, modifier = Modifier.weight(1f)) {
                        Text("Lock Preview")
                    }
                }
            }

            item {
                LaminaGlassCard {
                    Text("System Controls & Capability States", style = MaterialTheme.typography.titleMedium)
                    Box(modifier = Modifier.height(370.dp)) {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(state.controlTiles, key = { it.id }) { tile ->
                                ControlTileCard(
                                    tile = tile,
                                    onClick = { viewModel.onTileTapped(tile.id) },
                                )
                            }
                        }
                    }
                }
            }

            // Brightness & Volume Sliders
            item {
                val snap = state.controlSnapshot
                LaminaGlassCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Brightness6, contentDescription = null)
                            Text("Display Brightness", style = MaterialTheme.typography.titleMedium)
                        }
                        LaminaStatusPill(
                            text = if (snap.canWriteSystemSettings) "Direct API" else "Permission Needed",
                            containerColor = if (snap.canWriteSystemSettings) EmeraldSuccess.copy(alpha = 0.16f) else AmberWarning.copy(alpha = 0.16f),
                            contentColor = if (snap.canWriteSystemSettings) EmeraldSuccess else AmberWarning,
                        )
                    }
                    if (snap.canWriteSystemSettings) {
                        Slider(
                            value = snap.brightness0to255.toFloat(),
                            onValueChange = { viewModel.updateBrightness(it.roundToInt()) },
                            valueRange = 8f..255f,
                        )
                    } else {
                        Text(
                            "Grant Modify System Settings to control Android screen brightness directly.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(onClick = viewModel::openWriteSettingsScreen) {
                            Text("Grant Write Settings")
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null)
                        Text("Media Volume (${snap.volumes.mediaCurrent}/${snap.volumes.mediaMax})", style = MaterialTheme.typography.titleMedium)
                    }
                    Slider(
                        value = snap.volumes.mediaCurrent.toFloat(),
                        onValueChange = { viewModel.updateMediaVolume(it.roundToInt()) },
                        valueRange = 0f..snap.volumes.mediaMax.toFloat(),
                    )
                    Text("Ring Volume (${snap.volumes.ringCurrent}/${snap.volumes.ringMax})", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = snap.volumes.ringCurrent.toFloat(),
                        onValueChange = { viewModel.updateRingVolume(it.roundToInt()) },
                        valueRange = 0f..snap.volumes.ringMax.toFloat(),
                    )
                }
            }

            // Optional Floating Overlay Card
            item {
                val snap = state.controlSnapshot
                LaminaGlassCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Optional Floating Edge Overlay", style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (snap.canDrawOverlays) {
                                    "Overlay permission granted. Auto-hides on Keyguard/lock screen."
                                } else {
                                    "Not required for this in-app Control Center. Requests SYSTEM_ALERT_WINDOW only if enabled."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = state.companionPrefs.overlayEnabled && snap.canDrawOverlays,
                            onCheckedChange = { checked ->
                                if (checked && !snap.canDrawOverlays) {
                                    showOverlayDisclosure = true
                                } else {
                                    viewModel.setOverlayEnabled(checked)
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    if (showOverlayDisclosure) {
        AlertDialog(
            onDismissRequest = { showOverlayDisclosure = false },
            title = { Text("Overlay Permission Disclosure") },
            text = {
                Text(
                    "Lamina can optionally show a small edge handle to open the Control Center over normal apps. It automatically hides on the Android lock screen and never covers PIN, pattern, or biometric dialogs. You can disable it anytime.",
                )
            },
            dismissButton = {
                TextButton(onClick = { showOverlayDisclosure = false }) { Text("Cancel") }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showOverlayDisclosure = false
                        viewModel.openOverlayPermissionScreen()
                    },
                ) {
                    Text("Open Android Settings")
                }
            },
        )
    }
}

@Composable
private fun ControlTileCard(
    tile: ControlCenterTileModel,
    onClick: () -> Unit,
) {
    val (pillBg, pillFg) = when (tile.capabilityState) {
        ControlCapabilityState.INTERACTIVE_DIRECT -> EmeraldSuccess.copy(alpha = 0.16f) to EmeraldSuccess
        ControlCapabilityState.OPENS_SYSTEM_PANEL,
        ControlCapabilityState.OPENS_SETTINGS -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        ControlCapabilityState.REQUIRES_PERMISSION -> AmberWarning.copy(alpha = 0.16f) to AmberWarning
        ControlCapabilityState.UNAVAILABLE_ON_DEVICE -> CrimsonDanger.copy(alpha = 0.16f) to CrimsonDanger
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = tile.capabilityState != ControlCapabilityState.UNAVAILABLE_ON_DEVICE, onClick = onClick)
            .semantics { contentDescription = "${tile.title}: ${tile.subtitle}" },
        shape = RoundedCornerShape(18.dp),
        color = if (tile.isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, if (tile.isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(tile.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (tile.id == "flashlight") {
                    Icon(Icons.Rounded.FlashlightOn, contentDescription = null, modifier = Modifier.size(16.dp))
                } else if (tile.id == "wifi") {
                    Icon(Icons.Rounded.Wifi, contentDescription = null, modifier = Modifier.size(16.dp))
                } else {
                    Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            }
            Text(
                tile.subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            LaminaStatusPill(text = tile.capabilityState.badge, containerColor = pillBg, contentColor = pillFg)
        }
    }
}

// 2. Notification Companion Screen
@Composable
fun NotificationCompanionScreen(
    viewModel: CompanionViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    RefreshCompanionSignalsOnResume { viewModel.refreshSystemSignals() }
    var showListenerConsent by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        LaminaTopBar(title = "Notification Companion", onBack = onBack)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                LaminaInfoBanner(
                    title = "Local-Only Companion (Not System Shade)",
                    body = "Notifications are processed strictly in-memory when Notification Access is enabled, never uploaded off-device, and cleared immediately if access is revoked. Does not replace Android's notification shade.",
                )
            }

            item {
                LaminaGlassCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Notification Listener Status", style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (state.listenerConnected) {
                                    "Connected locally (${state.visibleNotifications.size} visible alert(s))"
                                } else {
                                    "Not granted or inactive. Tap below after reviewing privacy notice."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        LaminaStatusPill(
                            text = if (state.listenerConnected) "Connected" else "Inactive",
                            containerColor = if (state.listenerConnected) EmeraldSuccess.copy(alpha = 0.16f) else AmberWarning.copy(alpha = 0.16f),
                            contentColor = if (state.listenerConnected) EmeraldSuccess else AmberWarning,
                        )
                    }
                    Button(
                        onClick = { showListenerConsent = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (state.listenerConnected) "Manage Notification Access" else "Enable Notification Access")
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Privacy Redaction (Hide message body)")
                        Switch(
                            checked = state.companionPrefs.privacyRedactionEnabled,
                            onCheckedChange = viewModel::togglePrivacyRedaction,
                        )
                    }
                }
            }

            if (state.allNotificationPackages.isNotEmpty()) {
                item {
                    LaminaGlassCard {
                        Text("App Package Filter (Tap to Hide/Show)", style = MaterialTheme.typography.titleMedium)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(state.allNotificationPackages, key = { it.first }) { (pkg, appName) ->
                                val isHidden = pkg in state.companionPrefs.blockedNotificationPackages
                                FilterChip(
                                    selected = !isHidden,
                                    onClick = { viewModel.togglePackageFilter(pkg) },
                                    label = { Text(appName) },
                                )
                            }
                        }
                    }
                }
            }

            if (state.visibleNotifications.isEmpty()) {
                item {
                    LaminaGlassCard {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Notifications, contentDescription = null)
                            Text(
                                if (state.listenerConnected) {
                                    "No active notifications matching current package filters."
                                } else {
                                    "Enable Notification Listener access above to view companion summaries."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            } else {
                items(state.visibleNotifications, key = { it.key }) { item ->
                    LaminaGlassCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.appName, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                Text(item.title, style = MaterialTheme.typography.titleSmall)
                                if (item.text.isNotBlank()) {
                                    Text(
                                        item.text,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (item.isClearable) {
                                IconButton(onClick = { viewModel.dismissCompanionNotification(item.key) }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Dismiss notification")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showListenerConsent) {
        AlertDialog(
            onDismissRequest = { showListenerConsent = false },
            title = { Text("Notification Access Privacy Notice") },
            text = {
                Text(
                    "Lamina reads notifications strictly locally inside RAM to show companion summaries and lock-preview counts. Nothing is logged to external servers or uploaded. You can revoke access at any time in Android Settings.",
                )
            },
            dismissButton = {
                TextButton(onClick = { showListenerConsent = false }) { Text("Cancel") }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showListenerConsent = false
                        viewModel.openNotificationListenerScreen()
                    },
                ) {
                    Text("Open Notification Access")
                }
            },
        )
    }
}

// 3. Lock Screen Companion
@Composable
fun LockCompanionScreen(
    viewModel: CompanionViewModel,
    onBack: () -> Unit,
    onOpenWallpapers: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    RefreshCompanionSignalsOnResume { viewModel.refreshSystemSignals() }
    val tokens = rememberLaminaVisualTokens(
        theme = state.activeTheme,
        gridConfig = state.gridConfig,
        darkModeOverride = state.appSettings.darkModeOverride,
    )
    val selectedStyle = LockClockStyleOption.entries.firstOrNull {
        it.wireId == state.companionPrefs.lockClockStyle
    } ?: LockClockStyleOption.CLASSIC_STACK
    val battery = state.controlSnapshot.batteryTelemetry

    Column(modifier = Modifier.fillMaxSize()) {
        LaminaTopBar(title = "Lock Screen Companion", onBack = onBack)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                LaminaInfoBanner(
                    title = "Keyguard Security Boundary Preserved",
                    body = "Lamina provides companion clock styling, wallpaper previews, and live battery metrics. It never disables, replaces, or weakens Android's PIN, pattern, password, or biometric Keyguard.",
                )
            }

            // Simulated Interactive Lock Companion Card
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(310.dp),
                    shape = RoundedCornerShape(28.dp),
                    border = BorderStroke(1.dp, tokens.glassBorderColor),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Brush.linearGradient(tokens.gradientStops))
                            .padding(20.dp),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.SpaceBetween,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(Icons.Rounded.Lock, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Text("Companion Clock Preview", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
                            }

                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Wednesday · Nov 26", color = Color.White.copy(alpha = 0.9f), fontSize = 14.sp)
                                val clockFont = when (selectedStyle) {
                                    LockClockStyleOption.EDITORIAL_SERIF -> FontFamily.Serif
                                    LockClockStyleOption.COMPACT_INLINE -> FontFamily.Monospace
                                    else -> tokens.fontFamily
                                }
                                Text(
                                    text = "9:41",
                                    color = if (selectedStyle == LockClockStyleOption.DUAL_TONE) tokens.accentColor else Color.White,
                                    fontSize = if (selectedStyle == LockClockStyleOption.COMPACT_INLINE) 48.sp else 64.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFamily = clockFont,
                                )
                            }

                            if (state.companionPrefs.lockShowChargingTelemetry) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = Color.Black.copy(alpha = 0.38f),
                                    border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.25f)),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(Icons.Rounded.BatteryChargingFull, contentDescription = null, tint = EmeraldSuccess, modifier = Modifier.size(18.dp))
                                        Text(
                                            text = "${battery.levelPercent}% · ${battery.chargingSource} · ${battery.temperatureCelsius}°C (${battery.healthLabel})",
                                            color = Color.White,
                                            fontSize = 12.sp,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                LaminaGlassCard {
                    Text("Clock Typography & Layout Style", style = MaterialTheme.typography.titleMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(LockClockStyleOption.entries) { opt ->
                            FilterChip(
                                selected = selectedStyle == opt,
                                onClick = { viewModel.setLockClockStyle(opt.wireId) },
                                label = { Text(opt.label) },
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Show Live Battery & Charging Telemetry")
                        Switch(
                            checked = state.companionPrefs.lockShowChargingTelemetry,
                            onCheckedChange = viewModel::toggleChargingTelemetry,
                        )
                    }
                    Button(onClick = onOpenWallpapers, modifier = Modifier.fillMaxWidth()) {
                        Text("Configure Lock Wallpaper")
                    }
                }
            }

            item {
                LaminaGlassCard {
                    Text("Always-On Display (AOD) Compatibility", style = MaterialTheme.typography.titleMedium)
                    Text(
                        state.controlSnapshot.aodSupportedNote,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(onClick = viewModel::openDisplaySettingsScreen, modifier = Modifier.fillMaxWidth()) {
                        Text("Open Android Display Settings")
                    }
                }
            }
        }
    }
}

// 4. Unified Permissions Dashboard + Quick Settings Tiles + Window Bar Contrast
@Composable
fun PermissionsDashboardScreen(
    viewModel: CompanionViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    RefreshCompanionSignalsOnResume { viewModel.refreshSystemSignals() }

    Column(modifier = Modifier.fillMaxSize()) {
        LaminaTopBar(title = "Permissions & System Tiles", onBack = onBack)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(state.permissionItems, key = { it.id }) { item ->
                LaminaGlassCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.title, style = MaterialTheme.typography.titleMedium)
                            Text(
                                item.category,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        LaminaStatusPill(
                            text = item.statusLabel,
                            containerColor = if (item.isGranted) EmeraldSuccess.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = if (item.isGranted) EmeraldSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(item.scopeExplanation, style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        when (item.id) {
                            "perm-overlay" -> {
                                OutlinedButton(onClick = viewModel::openOverlayPermissionScreen) {
                                    Text(item.actionLabel)
                                }
                                if (item.canRevokeInApp && state.companionPrefs.overlayEnabled) {
                                    TextButton(onClick = { viewModel.setOverlayEnabled(false) }) {
                                        Text("Disable Overlay")
                                    }
                                }
                            }
                            "perm-notifications" -> {
                                OutlinedButton(onClick = viewModel::openNotificationListenerScreen) {
                                    Text(item.actionLabel)
                                }
                            }
                            "perm-wallpaper-write" -> {
                                OutlinedButton(onClick = viewModel::openWriteSettingsScreen) {
                                    Text("Write Settings")
                                }
                                OutlinedButton(onClick = viewModel::openDndPolicyScreen) {
                                    Text("DND Policy")
                                }
                            }
                        }
                    }
                }
            }

            // Status & Navigation Bar Appearance (Launcher & App Windows)
            item {
                LaminaGlassCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Security, contentDescription = null)
                        Text("Window Status & Navigation Bars", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        "Configures light/dark system bar icons and transient immersive mode strictly inside Lamina's own windows. Does not modify global SystemUI across other apps.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Immersive Launcher Status Bar")
                        Switch(
                            checked = state.gridConfig.windowImmersiveMode,
                            onCheckedChange = { viewModel.setWindowBarAppearance(it, state.gridConfig.lightStatusBarIcons) },
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = state.gridConfig.lightStatusBarIcons == null,
                            onClick = { viewModel.setWindowBarAppearance(state.gridConfig.windowImmersiveMode, null) },
                            label = { Text("Auto") },
                        )
                        FilterChip(
                            selected = state.gridConfig.lightStatusBarIcons == false,
                            onClick = { viewModel.setWindowBarAppearance(state.gridConfig.windowImmersiveMode, false) },
                            label = { Text("White Icons") },
                        )
                        FilterChip(
                            selected = state.gridConfig.lightStatusBarIcons == true,
                            onClick = { viewModel.setWindowBarAppearance(state.gridConfig.windowImmersiveMode, true) },
                            label = { Text("Dark Icons") },
                        )
                    }
                }
            }

            // Custom Quick Settings Tile Management
            item {
                LaminaGlassCard {
                    Text("Quick Settings Tiles (Optional TileService)", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Enable or prompt Android (API 33+) to add individual Lamina tiles. You can disable any tile below to remove it cleanly.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    state.quickSettingsTiles.forEach { tile ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(tile.title, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    tile.subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(onClick = { viewModel.requestAddQuickSettingsTile(tile) }) {
                                Text("Add Tile")
                            }
                            Spacer(Modifier.width(4.dp))
                            Switch(
                                checked = tile.componentEnabled,
                                onCheckedChange = { enabled -> viewModel.setTileComponentEnabled(tile.serviceClassName, enabled) },
                            )
                        }
                    }
                }
            }
        }
    }
}
