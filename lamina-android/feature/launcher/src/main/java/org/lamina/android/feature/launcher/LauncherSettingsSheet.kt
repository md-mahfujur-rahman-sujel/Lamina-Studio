package org.lamina.android.feature.launcher

import android.os.Build
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.lamina.android.core.designsystem.EmeraldSuccess
import org.lamina.android.core.designsystem.LaminaGlassCard
import org.lamina.android.core.designsystem.LaminaMotionEngine
import org.lamina.android.core.designsystem.LaminaStatusPill
import org.lamina.android.core.model.LauncherGestureAction
import org.lamina.android.core.model.LauncherGesturePreferences
import org.lamina.android.core.model.LauncherGridConfig
import org.lamina.android.core.model.LauncherWallpaperSource
import org.lamina.android.core.model.MotionPresetId
import kotlin.math.roundToInt

private val accentPresets = listOf(
    null to "Theme Default",
    "#007AFF" to "Cobalt Blue",
    "#38BDF8" to "Sky Cyan",
    "#10B981" to "Emerald",
    "#D97706" to "Bronze",
    "#EC4899" to "Rose",
)

@Composable
fun LauncherSettingsSheet(
    state: LauncherUiState,
    onClose: () -> Unit,
    onRequestSetDefaultLauncher: () -> Unit,
    onOpenSystemHomeSettings: () -> Unit,
    onOpenLaminaStudio: () -> Unit,
    onUpdateGridConfig: ((LauncherGridConfig) -> LauncherGridConfig) -> Unit,
    onUpdateGesturePrefs: ((LauncherGesturePreferences) -> LauncherGesturePreferences) -> Unit,
    onPruneUnavailable: () -> Unit,
    onResetLayout: () -> Unit,
    onApplyTheme: (String) -> Unit = {},
    onRestoreSnapshot: () -> Unit = {},
    onResetThemeDefaults: () -> Unit = {},
    onDarkModeChange: (String) -> Unit = {},
    onAccentOverrideChange: (String?) -> Unit = {},
    onDynamicAccentChange: (Boolean) -> Unit = {},
    onReducedEffectsChange: (Boolean) -> Unit = {},
    onAdaptiveIconBgChange: (Boolean, String?) -> Unit = { _, _ -> },
    onOpenWidgetPicker: () -> Unit = {},
    onWidgetSpacingChange: (Int) -> Unit = {},
    onMotionPresetChange: (String) -> Unit = {},
    onImmersiveBarsChange: (Boolean) -> Unit = {},
    onOpenControlCenter: () -> Unit = {},
) {
    Surface(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Lamina Launcher Settings", style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close launcher settings")
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Phase 2B Visual Theme & Glass Controls
                item {
                    LaminaGlassCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Visual Theme Engine (Phase 2B)", style = MaterialTheme.typography.titleMedium)
                            LaminaStatusPill(
                                text = state.activeTheme?.name ?: "Default Look",
                                containerColor = EmeraldSuccess.copy(alpha = 0.16f),
                                contentColor = EmeraldSuccess,
                            )
                        }
                        if (state.availableThemes.isNotEmpty()) {
                            Text("Quick Switch Applied Theme:", style = MaterialTheme.typography.labelMedium)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(state.availableThemes, key = { it.packageId }) { theme ->
                                    FilterChip(
                                        selected = state.activeTheme?.packageId == theme.packageId,
                                        onClick = { onApplyTheme(theme.packageId) },
                                        label = { Text(theme.name) },
                                    )
                                }
                            }
                        }
                        Text("Surface Mode", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("system" to "Theme/Sys", "light" to "Light", "dark" to "Dark").forEach { (id, label) ->
                                FilterChip(
                                    selected = state.appSettings.darkModeOverride == id,
                                    onClick = { onDarkModeChange(id) },
                                    label = { Text(label) },
                                )
                            }
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Dynamic Material You Accent (Android 12+)")
                                Switch(
                                    checked = state.themeAppState.useDynamicSystemAccent,
                                    onCheckedChange = onDynamicAccentChange,
                                )
                            }
                        }
                        Text("Accent Color Override", style = MaterialTheme.typography.labelMedium)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(accentPresets) { (hex, label) ->
                                FilterChip(
                                    selected = state.themeAppState.userAccentOverrideHex == hex && !state.themeAppState.useDynamicSystemAccent,
                                    onClick = { onAccentOverrideChange(hex) },
                                    label = { Text(label) },
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Reduced Visual Effects")
                                Text(
                                    "Replaces real blur & shadows with crisp high-contrast surfaces",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = state.themeAppState.reducedEffectsMode,
                                onCheckedChange = onReducedEffectsChange,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Adaptive Icon Backplates")
                            Switch(
                                checked = state.themeAppState.adaptiveIconBackgroundEnabled,
                                onCheckedChange = { enabled -> onAdaptiveIconBgChange(enabled, null) },
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = onRestoreSnapshot,
                                enabled = state.themeAppState.previousSnapshot != null,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Restore Snapshot")
                            }
                            OutlinedButton(
                                onClick = onResetThemeDefaults,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Reset Theme")
                            }
                        }
                    }
                }

                item {
                    LaminaGlassCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Default Android Home Role", style = MaterialTheme.typography.titleMedium)
                            LaminaStatusPill(
                                text = if (state.homeRoleStatus.isDefaultHome) "Active Default" else "Optional",
                                containerColor = if (state.homeRoleStatus.isDefaultHome) {
                                    EmeraldSuccess.copy(alpha = 0.16f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                contentColor = if (state.homeRoleStatus.isDefaultHome) {
                                    EmeraldSuccess
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                        Text(state.homeRoleStatus.statusNote, style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            if (!state.homeRoleStatus.isDefaultHome) {
                                Button(onClick = onRequestSetDefaultLauncher, modifier = Modifier.weight(1f)) {
                                    Text("Set as Default Home")
                                }
                            }
                            OutlinedButton(onClick = onOpenSystemHomeSettings, modifier = Modifier.weight(1f)) {
                                Text("Switch Launcher")
                            }
                        }
                        OutlinedButton(onClick = onOpenLaminaStudio, modifier = Modifier.fillMaxWidth()) {
                            Text("Open Lamina Theme Studio")
                        }
                    }
                }

                item {
                    val grid = state.gridConfig
                    LaminaGlassCard {
                        Text("Home Screen Grid & Icons", style = MaterialTheme.typography.titleMedium)
                        Text("Grid Columns: ${grid.gridColumns} (adapts to this window)")
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            (4..10).forEach { cols ->
                                FilterChip(
                                    selected = grid.gridColumns == cols,
                                    onClick = { onUpdateGridConfig { it.copy(gridColumns = cols) } },
                                    label = { Text("$cols cols") },
                                )
                            }
                        }
                        Text("Grid Rows: ${grid.gridRows}")
                        Slider(
                            value = grid.gridRows.toFloat(),
                            onValueChange = { v -> onUpdateGridConfig { it.copy(gridRows = v.roundToInt()) } },
                            valueRange = 4f..6f,
                            steps = 1,
                        )
                        Text("App Icon Size: ${grid.iconSizeDp} dp")
                        Slider(
                            value = grid.iconSizeDp.toFloat(),
                            onValueChange = { v -> onUpdateGridConfig { it.copy(iconSizeDp = v.roundToInt()) } },
                            valueRange = 44f..64f,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Show Application Labels")
                            Switch(
                                checked = grid.showAppLabels,
                                onCheckedChange = { checked -> onUpdateGridConfig { it.copy(showAppLabels = checked) } },
                            )
                        }
                    }
                }

                item {
                    val grid = state.gridConfig
                    LaminaGlassCard {
                        Text("Floating Dock Configuration", style = MaterialTheme.typography.titleMedium)
                        Text("Dock App Count: ${grid.dockSlotCount}")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(3, 4, 5, 6).forEach { count ->
                                FilterChip(
                                    selected = grid.dockSlotCount == count,
                                    onClick = { onUpdateGridConfig { it.copy(dockSlotCount = count) } },
                                    label = { Text("$count") },
                                )
                            }
                        }
                        Text("Dock Icon Size: ${grid.dockIconSizeDp} dp")
                        Slider(
                            value = grid.dockIconSizeDp.toFloat(),
                            onValueChange = { v -> onUpdateGridConfig { it.copy(dockIconSizeDp = v.roundToInt()) } },
                            valueRange = 42f..60f,
                        )
                        Text("Dock Spacing: ${grid.dockSpacingDp} dp")
                        Slider(
                            value = grid.dockSpacingDp.toFloat(),
                            onValueChange = { v -> onUpdateGridConfig { it.copy(dockSpacingDp = v.roundToInt()) } },
                            valueRange = 6f..22f,
                        )
                        Text("Dock Glass Opacity: ${(grid.dockTranslucentAlpha * 100).roundToInt()}%")
                        Slider(
                            value = grid.dockTranslucentAlpha,
                            onValueChange = { v -> onUpdateGridConfig { it.copy(dockTranslucentAlpha = v) } },
                            valueRange = 0.30f..0.95f,
                        )
                    }
                }

                item {
                    val grid = state.gridConfig
                    val activeProfile = LaminaMotionEngine.resolveMotionProfile(
                        animationConfig = state.activeTheme?.animationConfig,
                        userPresetOverride = grid.motionPreset,
                        reducedMotionAccessibility = state.appSettings.reducedMotion,
                    )
                    LaminaGlassCard {
                        Text("Widgets & Motion Physics (Phase 2C)", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(onClick = onOpenWidgetPicker, modifier = Modifier.weight(1f)) {
                                Text("Add Android Widget")
                            }
                            OutlinedButton(onClick = onOpenControlCenter, modifier = Modifier.weight(1f)) {
                                Text("Control Center")
                            }
                        }
                        Text("Widget Card Spacing: ${grid.widgetSpacingDp} dp")
                        Slider(
                            value = grid.widgetSpacingDp.toFloat(),
                            onValueChange = { onWidgetSpacingChange(it.roundToInt()) },
                            valueRange = 2f..18f,
                        )

                        Text("Shared Motion Physics Preset", style = MaterialTheme.typography.labelMedium)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                FilterChip(
                                    selected = grid.motionPreset == "theme-default",
                                    onClick = { onMotionPresetChange("theme-default") },
                                    label = { Text("Theme Default") },
                                )
                            }
                            items(MotionPresetId.entries) { preset ->
                                FilterChip(
                                    selected = grid.motionPreset == preset.wireId,
                                    onClick = { onMotionPresetChange(preset.wireId) },
                                    label = { Text(preset.displayName) },
                                )
                            }
                        }
                        Text(
                            text = if (activeProfile.reducedMotion) {
                                "Active Physics: ${activeProfile.preset.displayName} (accessibility reduced motion active)"
                            } else {
                                "Active Physics: ${activeProfile.preset.displayName} · Stiffness ${activeProfile.stiffness.roundToInt()} · Damping ${String.format(java.util.Locale.US, "%.2f", activeProfile.dampingRatio)} · ${activeProfile.durationMs}ms"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                item {
                    val currentSource = state.gridConfig.resolveWallpaperSource()
                    LaminaGlassCard {
                        Text("Launcher Wallpaper & Status Bars", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            LauncherWallpaperSource.entries.forEach { src ->
                                FilterChip(
                                    selected = currentSource == src,
                                    onClick = { onUpdateGridConfig { it.copy(wallpaperSource = src.name) } },
                                    label = { Text(src.label) },
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Immersive Launcher Status Bar")
                                Text(
                                    "Transient swipe-to-reveal bar scoped strictly to Lamina Home",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = state.gridConfig.windowImmersiveMode,
                                onCheckedChange = onImmersiveBarsChange,
                            )
                        }
                    }
                }

                item {
                    val gestures = state.gesturePrefs
                    LaminaGlassCard {
                        Text("Launcher-Local Gestures", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "System edge navigation bars remain protected and unobstructed.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        GestureSelectorRow(
                            label = "Swipe Up",
                            selected = gestures.resolveSwipeUp(),
                            onSelect = { action -> onUpdateGesturePrefs { it.copy(swipeUpAction = action.name) } },
                        )
                        GestureSelectorRow(
                            label = "Swipe Down",
                            selected = gestures.resolveSwipeDown(),
                            onSelect = { action -> onUpdateGesturePrefs { it.copy(swipeDownAction = action.name) } },
                        )
                        GestureSelectorRow(
                            label = "Double Tap",
                            selected = gestures.resolveDoubleTap(),
                            onSelect = { action -> onUpdateGesturePrefs { it.copy(doubleTapAction = action.name) } },
                        )
                        GestureSelectorRow(
                            label = "Long Press Empty Space",
                            selected = gestures.resolveLongPressEmpty(),
                            onSelect = { action -> onUpdateGesturePrefs { it.copy(longPressEmptyAction = action.name) } },
                        )
                    }
                }

                item {
                    LaminaGlassCard {
                        Text("Layout Maintenance", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = onPruneUnavailable, modifier = Modifier.weight(1f)) {
                                Text("Clean Unavailable")
                            }
                            OutlinedButton(onClick = onResetLayout, modifier = Modifier.weight(1f)) {
                                Text("Reset Layout")
                            }
                        }
                    }
                }

                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
private fun GestureSelectorRow(
    label: String,
    selected: LauncherGestureAction,
    onSelect: (LauncherGestureAction) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Box {
            OutlinedButton(onClick = { expanded = true }) {
                Text(selected.label)
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                LauncherGestureAction.entries.forEach { action ->
                    DropdownMenuItem(
                        text = { Text(action.label) },
                        onClick = {
                            expanded = false
                            onSelect(action)
                        },
                    )
                }
            }
        }
    }
}
