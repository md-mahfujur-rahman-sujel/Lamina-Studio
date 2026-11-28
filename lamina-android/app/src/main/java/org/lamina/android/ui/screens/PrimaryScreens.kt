package org.lamina.android.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Checkbox
import org.lamina.android.core.designsystem.AmberWarning
import org.lamina.android.core.designsystem.CrimsonDanger
import org.lamina.android.core.designsystem.EmeraldSuccess
import org.lamina.android.core.designsystem.LaminaGlassCard
import org.lamina.android.core.designsystem.LaminaInfoBanner
import org.lamina.android.core.designsystem.LaminaStatusPill
import org.lamina.android.core.designsystem.LaminaTopBar
import org.lamina.android.core.model.ActiveThemeApplicationState
import org.lamina.android.core.model.ComponentApplicationScope
import org.lamina.android.core.model.ComponentSupportLevel
import org.lamina.android.core.model.InstalledTheme
import org.lamina.android.core.model.LaminaAppSettings
import org.lamina.android.core.model.LauncherGridConfig
import org.lamina.android.core.model.ThemeApplyComponentSelection
import org.lamina.android.core.model.ThemeComponentSupportItem
import org.lamina.android.feature.preview.SimulatedDevicePreview
import org.lamina.android.ui.ImportUiState
import org.lamina.android.ui.LaminaUiState

// 1. Welcome / Onboarding
@Composable
fun WelcomeScreen(
    onGetStarted: () -> Unit,
    onOpenImport: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Spacer(Modifier.height(16.dp))
            Text(
                text = "Lamina Android",
                style = MaterialTheme.typography.headlineMedium,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Native Launcher & Theme Package Runtime",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Import versioned Standard Theme Packages (schema v2) exported by Lamina Studio, verify SHA-256 asset integrity transactionally, apply components selectively to the native Lamina Launcher, and inspect real Android build compatibility.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        item {
            LaminaGlassCard {
                Text("Safety & Capability Boundaries", style = MaterialTheme.typography.titleMedium)
                Text(
                    "• Standard Theme Packages run cleanly inside app storage without root.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "• Visual customizations apply to Lamina Launcher & Android WallpaperManager only—never modifying protected SystemUI, third-party apps, or lock-screen security.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "• Root modifications and system overlays remain strictly disabled in Phase 2B.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        item {
            Button(
                onClick = onGetStarted,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Enter Home Dashboard")
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onOpenImport,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.FileUpload, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Import Lamina Studio Package (.zip)")
            }
        }
    }
}

// 2. Home Dashboard
@Composable
fun HomeDashboardScreen(
    state: LaminaUiState,
    onOpenImport: () -> Unit,
    onOpenMarketplace: () -> Unit = {},
    onOpenLibrary: () -> Unit,
    onOpenPreview: () -> Unit,
    onOpenRootStudio: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenCompatibility: () -> Unit,
    onOpenLauncherHome: () -> Unit = {},
    onSelectDefaultHome: () -> Unit = {},
    onOpenControlCenter: () -> Unit = {},
    onOpenNotifications: () -> Unit = {},
    onOpenLockCompanion: () -> Unit = {},
    onOpenPermissions: () -> Unit = {},
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Lamina Android", style = MaterialTheme.typography.headlineMedium)
            Text(
                text = "Theme Runtime & Native Launcher Workspace",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        item {
            val active = state.activeTheme
            LaminaGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Active Runtime Profile", style = MaterialTheme.typography.titleMedium)
                    LaminaStatusPill(
                        text = if (active?.isSamplePreset == true) "Sample Preset" else "Imported v2",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                if (active != null) {
                    Text(active.name, style = MaterialTheme.typography.titleLarge)
                    Text(
                        active.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LaminaStatusPill(
                            text = active.lifecycleState.label,
                            containerColor = EmeraldSuccess.copy(alpha = 0.16f),
                            contentColor = EmeraldSuccess,
                        )
                        if (active.androidAppliedResources.isNotEmpty()) {
                            LaminaStatusPill(
                                text = active.androidAppliedResources.joinToString(", "),
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                    Text(
                        text = "${active.category} · ${active.compatibilityLabel} · ${active.verifiedAssetCount} verified assets",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onOpenPreview, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.PhoneAndroid, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Preview")
                    }
                    OutlinedButton(onClick = onOpenImport, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.FileUpload, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Import .zip")
                    }
                }
            }
        }

        item {
            val applied = state.themeAppState
            val launcherCount = applied.appliedComponents.values.count {
                it.scope == ComponentApplicationScope.LAMINA_LAUNCHER
            }
            val osCount = applied.appliedComponents.values.count {
                it.scope == ComponentApplicationScope.ANDROID_OS_RESOURCE
            }
            LaminaGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Native Home Launcher (Phase 2B)", style = MaterialTheme.typography.titleMedium)
                    LaminaStatusPill(
                        text = if (state.homeRoleStatus.isDefaultHome) "Default Home" else "Opt-In Ready",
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
                Text(
                    text = if (applied.activeAppliedThemeName != null) {
                        "Applied to Launcher: ${applied.activeAppliedThemeName} ($launcherCount launcher component(s), $osCount Android OS wallpaper slot(s))"
                    } else {
                        "Using default Lamina Launcher visual settings. Select any theme in Library to apply components."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    state.homeRoleStatus.statusNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = onOpenLauncherHome, modifier = Modifier.weight(1f)) {
                        Text("Open Home")
                    }
                    OutlinedButton(onClick = onSelectDefaultHome, modifier = Modifier.weight(1f)) {
                        Text(if (state.homeRoleStatus.isDefaultHome) "Switch Home" else "Set Default")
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
                    Text("System UI Companion (Phase 3)", style = MaterialTheme.typography.titleMedium)
                    LaminaStatusPill(
                        text = "Widgets + Controls",
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                Text(
                    "Capability-aware Control Center, opt-in Notification Companion, Lock Screen clock & battery preview, Quick Settings Tiles, and Permissions Dashboard.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = onOpenControlCenter, modifier = Modifier.weight(1f)) {
                        Text("Control Center")
                    }
                    OutlinedButton(onClick = onOpenNotifications, modifier = Modifier.weight(1f)) {
                        Text("Notifications")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onOpenLockCompanion, modifier = Modifier.weight(1f)) {
                        Text("Lock Companion")
                    }
                    OutlinedButton(onClick = onOpenPermissions, modifier = Modifier.weight(1f)) {
                        Text("Permissions & Tiles")
                    }
                }
            }
        }

        item {
            val dev = state.compatibilityReport?.deviceInfo
            LaminaGlassCard(modifier = Modifier.clickable(onClick = onOpenCompatibility)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Detected Android Device", style = MaterialTheme.typography.titleMedium)
                    LaminaStatusPill(
                        text = "Real Build API",
                        containerColor = EmeraldSuccess.copy(alpha = 0.16f),
                        contentColor = EmeraldSuccess,
                    )
                }
                if (dev != null) {
                    Text(
                        "${dev.manufacturer} ${dev.model} · Android ${dev.androidVersionRelease} (API ${dev.apiLevel})",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        state.compatibilityReport.rootAvailabilitySummary,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(onClick = onOpenMarketplace, modifier = Modifier.weight(1f)) {
                    Text("Marketplace")
                }
                OutlinedButton(onClick = onOpenLibrary, modifier = Modifier.weight(1f)) {
                    Text("Library (${state.themes.size})")
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onOpenRootStudio, modifier = Modifier.weight(1f)) {
                    Text("Root Studio")
                }
                OutlinedButton(onClick = onOpenBackup, modifier = Modifier.weight(1f)) {
                    Text("Snapshots")
                }
            }
        }

        item {
            LaminaGlassCard {
                Text("Recent Runtime Activity", style = MaterialTheme.typography.titleMedium)
                if (state.logs.isEmpty()) {
                    Text(
                        "No runtime events logged yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    state.logs.take(4).forEach { log ->
                        Text(
                            text = "[${log.category}] ${log.message}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

// 3. Theme Library
@Composable
fun ThemeLibraryScreen(
    state: LaminaUiState,
    onOpenImport: () -> Unit,
    onOpenDetails: (String) -> Unit,
    onActivateTheme: (String) -> Unit,
    onApplyThemeToLauncher: (String) -> Unit = {},
    onToggleFavorite: (String, Boolean) -> Unit,
    onDeleteTheme: (String) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var favoritesOnly by remember { mutableStateOf(false) }
    var selectedCategory by remember { mutableStateOf("All") }

    val categories = remember(state.themes) {
        listOf("All") + state.themes.map { it.category }.distinct()
    }

    val filtered = remember(state.themes, query, favoritesOnly, selectedCategory) {
        state.themes.filter { theme ->
            val matchesSearch = query.isBlank() ||
                theme.name.contains(query, ignoreCase = true) ||
                theme.author.contains(query, ignoreCase = true) ||
                theme.packageId.contains(query, ignoreCase = true)
            val matchesFav = !favoritesOnly || theme.isFavorite
            val matchesCat = selectedCategory == "All" || theme.category == selectedCategory
            matchesSearch && matchesFav && matchesCat
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LaminaTopBar(
            title = "Theme Library",
            actions = {
                TextButton(onClick = onOpenImport) {
                    Text("Import .zip")
                }
            },
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Search installed themes or package ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = favoritesOnly,
                            onClick = { favoritesOnly = !favoritesOnly },
                            label = { Text("Favorites") },
                        )
                    }
                    items(categories) { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat) },
                        )
                    }
                }
            }

            if (filtered.isEmpty()) {
                item {
                    LaminaGlassCard {
                        Text("No matching themes found.", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Clear filters or import a Standard Theme Package v2 .zip exported by Lamina Studio.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            } else {
                items(filtered, key = { it.packageId }) { theme ->
                    val isAppliedInLauncher = state.themeAppState.activeAppliedThemeId == theme.packageId
                    LaminaGlassCard(modifier = Modifier.clickable { onOpenDetails(theme.packageId) }) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(theme.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${theme.packageId} · v${theme.version}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Row {
                                IconButton(onClick = { onToggleFavorite(theme.packageId, theme.isFavorite) }) {
                                    Icon(
                                        imageVector = if (theme.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                        contentDescription = "Toggle favorite",
                                        tint = if (theme.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (!theme.isSamplePreset) {
                                    IconButton(onClick = { onDeleteTheme(theme.packageId) }) {
                                        Icon(
                                            imageVector = Icons.Rounded.Delete,
                                            contentDescription = "Delete package",
                                            tint = CrimsonDanger,
                                        )
                                    }
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            LaminaStatusPill(
                                text = if (isAppliedInLauncher) "Active in Launcher" else theme.lifecycleState.label,
                                containerColor = if (isAppliedInLauncher || theme.isActive) {
                                    EmeraldSuccess.copy(alpha = 0.18f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                contentColor = if (isAppliedInLauncher || theme.isActive) {
                                    EmeraldSuccess
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                            LaminaStatusPill(
                                text = if (theme.isSamplePreset) "Sample" else "${theme.verifiedAssetCount} assets",
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { onApplyThemeToLauncher(theme.packageId) },
                            ) {
                                Text(if (isAppliedInLauncher) "Reapply" else "Apply Launcher")
                            }
                            OutlinedButton(
                                onClick = { onActivateTheme(theme.packageId) },
                            ) {
                                Text("Preview")
                            }
                            OutlinedButton(onClick = { onOpenDetails(theme.packageId) }) {
                                Text("Select")
                            }
                        }
                    }
                }
            }
        }
    }
}

// 4. Import Theme (Storage Access Framework + Transactional SHA-256 Validation)
@Composable
fun ImportThemeScreen(
    importState: ImportUiState,
    onBack: () -> Unit,
    onSelectZipUri: (android.net.Uri, Boolean) -> Unit,
    onReset: () -> Unit,
    onOpenPreview: () -> Unit,
    onOpenDetails: (String) -> Unit,
) {
    var replaceExisting by remember { mutableStateOf(false) }
    var lastSelectedUri by remember { mutableStateOf<android.net.Uri?>(null) }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            lastSelectedUri = uri
            onSelectZipUri(uri, replaceExisting)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LaminaTopBar(title = "Import Theme Package", onBack = onBack)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                LaminaInfoBanner(
                    title = "Transactional Schema v2 Runtime",
                    body = "Select a Standard Theme Package (.zip) exported from Lamina Studio. The importer validates manifest.json, blocks scripts and path traversal, checks SHA-256 asset digests in staging, and commits atomically.",
                )
            }

            item {
                LaminaGlassCard {
                    Text("Android Storage Access Framework", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Only Standard Theme Packages (schemaVersion 2, rootRequired: false) are accepted. Root development scaffolds and executable scripts are blocked.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Replace Existing Package on Reimport", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Validates the new .zip in staging before replacing an installed theme with the same ID.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = replaceExisting,
                            onCheckedChange = { replaceExisting = it },
                        )
                    }
                    Button(
                        onClick = {
                            onReset()
                            launcher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                        },
                        enabled = importState !is ImportUiState.Importing,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.FileUpload, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Choose .zip Package")
                    }
                }
            }

            item {
                when (importState) {
                    ImportUiState.Idle -> Unit
                    ImportUiState.Importing -> {
                        LaminaGlassCard {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CircularProgressIndicator()
                                Text("Validating archive, SHA-256 hashes, and asset headers in staging…")
                            }
                        }
                    }
                    is ImportUiState.Succeeded -> {
                        LaminaGlassCard {
                            LaminaStatusPill(
                                text = "Import Committed",
                                containerColor = EmeraldSuccess.copy(alpha = 0.16f),
                                contentColor = EmeraldSuccess,
                            )
                            Text(importState.themeName, style = MaterialTheme.typography.titleLarge)
                            Text(
                                "Package ID: ${importState.packageId} · ${importState.verifiedFiles} SHA-256 verified files extracted.",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            importState.warnings.forEach { warn ->
                                Text("Note: $warn", style = MaterialTheme.typography.labelMedium, color = AmberWarning)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = onOpenPreview, modifier = Modifier.weight(1f)) {
                                    Text("Open Preview")
                                }
                                OutlinedButton(
                                    onClick = { onOpenDetails(importState.packageId) },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Apply Components")
                                }
                            }
                        }
                    }
                    is ImportUiState.Failed -> {
                        LaminaGlassCard {
                            LaminaStatusPill(
                                text = "Import Rejected (${importState.stage})",
                                containerColor = CrimsonDanger.copy(alpha = 0.16f),
                                contentColor = CrimsonDanger,
                            )
                            Text(
                                "Staging directory was rolled back and deleted cleanly.",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            importState.errors.forEach { err ->
                                Text("• $err", style = MaterialTheme.typography.bodyMedium, color = CrimsonDanger)
                            }
                            val retryUri = lastSelectedUri
                            if (importState.isDuplicatePackage && retryUri != null) {
                                Spacer(Modifier.height(4.dp))
                                Button(
                                    onClick = {
                                        replaceExisting = true
                                        onSelectZipUri(retryUri, true)
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Replace & Reimport Existing Package")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// 5. Theme Details (with Selective Component Application & Rollback)
@Composable
fun ThemeDetailsScreen(
    theme: InstalledTheme?,
    themeAppState: ActiveThemeApplicationState = ActiveThemeApplicationState(),
    componentSupport: List<ThemeComponentSupportItem> = emptyList(),
    onBack: () -> Unit,
    onActivate: () -> Unit,
    onApplySelectedToLauncher: (ThemeApplyComponentSelection) -> Unit = {},
    onRestorePreviousSnapshot: () -> Unit = {},
    onResetLauncherDefaults: () -> Unit = {},
    onToggleFavorite: (Boolean) -> Unit,
    onOpenPreview: () -> Unit,
    onOpenLauncherHome: () -> Unit = {},
    onOpenReimport: () -> Unit = {},
    onDelete: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        LaminaTopBar(title = "Theme Details", onBack = onBack)

        if (theme == null) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Theme package not found.", style = MaterialTheme.typography.titleMedium)
            }
            return
        }

        var selection by remember(theme.packageId) { mutableStateOf(ThemeApplyComponentSelection()) }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                LaminaGlassCard {
                    Text(theme.name, style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "${theme.packageId} · v${theme.version} · By ${theme.author}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(theme.description, style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LaminaStatusPill(
                            text = theme.compatibilityLabel,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        LaminaStatusPill(
                            text = theme.lifecycleState.label,
                            containerColor = EmeraldSuccess.copy(alpha = 0.16f),
                            contentColor = EmeraldSuccess,
                        )
                        LaminaStatusPill(
                            text = if (theme.isSamplePreset) "Sample Preset" else "${theme.verifiedAssetCount} SHA-256 Files",
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Selective Component Application Card (Phase 2B)
            item {
                LaminaGlassCard {
                    Text("Selective Launcher Application (Phase 2B)", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Choose which theme components apply to the native Lamina Launcher. Android SystemUI, lock security, and system-wide fonts remain untouched.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    ComponentCheckRow("Launcher Wallpaper Backdrop", selection.applyWallpaperInLauncher) {
                        selection = selection.copy(applyWallpaperInLauncher = it)
                    }
                    ComponentCheckRow("Icon Pack & Squircle/Corner Geometry", selection.applyIconsAndShapes) {
                        selection = selection.copy(applyIconsAndShapes = it)
                    }
                    ComponentCheckRow("Launcher Typography (TTF/OTF in Lamina)", selection.applyTypography) {
                        selection = selection.copy(applyTypography = it)
                    }
                    ComponentCheckRow("Surface Colors, Accents & Glass Blur", selection.applyColorsAndGlass) {
                        selection = selection.copy(applyColorsAndGlass = it)
                    }
                    ComponentCheckRow("Grid Columns, Icon Size & Dock Alpha", selection.applyGridAndDockLayout) {
                        selection = selection.copy(applyGridAndDockLayout = it)
                    }
                    ComponentCheckRow("Preserve Existing Manual Icon Overrides", selection.preserveManualIconOverrides) {
                        selection = selection.copy(preserveManualIconOverrides = it)
                    }

                    Button(
                        onClick = { onApplySelectedToLauncher(selection) },
                        enabled = selection.hasAnySelected(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Apply Selected to Native Launcher")
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = onRestorePreviousSnapshot,
                            enabled = themeAppState.previousSnapshot != null,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Restore Snapshot")
                        }
                        OutlinedButton(
                            onClick = onResetLauncherDefaults,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Reset Defaults")
                        }
                    }

                    OutlinedButton(onClick = onOpenLauncherHome, modifier = Modifier.fillMaxWidth()) {
                        Text("Open Native Lamina Home")
                    }
                }
            }

            if (themeAppState.appliedComponents.isNotEmpty()) {
                item {
                    LaminaGlassCard {
                        Text("Currently Applied Components", style = MaterialTheme.typography.titleMedium)
                        themeAppState.appliedComponents.values.forEach { rec ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(rec.component.label, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${rec.sourceThemeName} · ${rec.detail}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                LaminaStatusPill(
                                    text = if (rec.scope == ComponentApplicationScope.ANDROID_OS_RESOURCE) "Android OS" else "Launcher",
                                    containerColor = if (rec.scope == ComponentApplicationScope.ANDROID_OS_RESOURCE) {
                                        EmeraldSuccess.copy(alpha = 0.16f)
                                    } else {
                                        MaterialTheme.colorScheme.primaryContainer
                                    },
                                    contentColor = if (rec.scope == ComponentApplicationScope.ANDROID_OS_RESOURCE) {
                                        EmeraldSuccess
                                    } else {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    },
                                )
                            }
                        }
                    }
                }
            }

            item {
                LaminaGlassCard {
                    Text("Package Manifest & Integrity", style = MaterialTheme.typography.titleMedium)
                    Text("Category: ${theme.category} (${theme.appearance} mode)", style = MaterialTheme.typography.bodyMedium)
                    Text("Lifecycle State: ${theme.lifecycleState.label}", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = if (theme.androidAppliedResources.isEmpty()) {
                            "Applied Android OS Resources: None (in-app runtime only)"
                        } else {
                            "Applied Android OS Resources: ${theme.androidAppliedResources.joinToString(", ")}"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text("Minimum Android API: ${theme.minimumAndroidApi}", style = MaterialTheme.typography.bodyMedium)
                    Text("Font Descriptor: ${theme.fontDescriptor.displayName}", style = MaterialTheme.typography.bodyMedium)
                    if (theme.fontCompatibilityNote.isNotBlank()) {
                        Text(
                            theme.fontCompatibilityNote,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (theme.fontRenderableOnAndroid) EmeraldSuccess else AmberWarning,
                        )
                    }
                    Text("Icons Indexed: ${theme.iconPackConfig.icons.size}", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        theme.unsignedIntegrityNote,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (componentSupport.isNotEmpty()) {
                item {
                    LaminaGlassCard {
                        Text("Component Support & Unsupported Features", style = MaterialTheme.typography.titleMedium)
                        componentSupport.forEach { support ->
                            val (bg, fg) = when (support.level) {
                                ComponentSupportLevel.SUPPORTED_ANDROID_API,
                                ComponentSupportLevel.SUPPORTED_IN_LAMINA -> EmeraldSuccess.copy(alpha = 0.16f) to EmeraldSuccess
                                ComponentSupportLevel.FALLBACK_ONLY -> AmberWarning.copy(alpha = 0.16f) to AmberWarning
                                ComponentSupportLevel.UNSUPPORTED_IN_STANDARD_MODE -> CrimsonDanger.copy(alpha = 0.16f) to CrimsonDanger
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(support.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                    LaminaStatusPill(text = support.level.label, containerColor = bg, contentColor = fg)
                                }
                                Text(support.summary, style = MaterialTheme.typography.bodySmall)
                                Text(
                                    support.limitation,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onActivate, modifier = Modifier.weight(1f)) {
                        Text("Preview Theme")
                    }
                    OutlinedButton(
                        onClick = { onToggleFavorite(theme.isFavorite) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(if (theme.isFavorite) "Unfavorite" else "Favorite")
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onOpenPreview, modifier = Modifier.weight(1f)) {
                        Text("Simulated Preview")
                    }
                    if (!theme.isSamplePreset) {
                        OutlinedButton(onClick = onOpenReimport, modifier = Modifier.weight(1f)) {
                            Text("Reimport .zip")
                        }
                    }
                }
                if (!theme.isSamplePreset) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = onDelete, modifier = Modifier.fillMaxWidth()) {
                        Text("Remove Package", color = CrimsonDanger)
                    }
                }
            }
        }
    }
}

@Composable
private fun ComponentCheckRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
    }
}

// 6. Theme Preview
@Composable
fun ThemePreviewScreen(
    theme: InstalledTheme?,
    settings: LaminaAppSettings,
    themeAppState: ActiveThemeApplicationState = ActiveThemeApplicationState(),
    gridConfig: LauncherGridConfig = LauncherGridConfig(),
    onBack: () -> Unit,
    onOpenStudio: () -> Unit,
    onApplyThemeToLauncher: (String) -> Unit = {},
) {
    Column(modifier = Modifier.fillMaxSize()) {
        LaminaTopBar(
            title = "Theme Preview",
            onBack = onBack,
            actions = {
                TextButton(onClick = onOpenStudio) { Text("Customize") }
            },
        )

        if (theme == null) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Select or import a theme to preview.", style = MaterialTheme.typography.titleMedium)
            }
            return
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SimulatedDevicePreview(
                    theme = theme,
                    gridConfig = gridConfig,
                    darkModeOverride = settings.darkModeOverride,
                    userAccentOverrideHex = themeAppState.userAccentOverrideHex,
                    useDynamicSystemAccent = themeAppState.useDynamicSystemAccent,
                    reducedTransparencyOverride = settings.reducedTransparency || themeAppState.reducedEffectsMode,
                    reducedMotionOverride = settings.reducedMotion,
                    adaptiveIconBackgroundHex = themeAppState.adaptiveIconBackgroundHex,
                )
            }
            item {
                Button(
                    onClick = { onApplyThemeToLauncher(theme.packageId) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Apply All Launcher Components Now")
                }
            }
            item {
                LaminaGlassCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Shared Visual Token Boundary", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                    Text(
                        "Preview and Native Lamina Launcher share the exact same LaminaVisualTokens engine for colors, glass blur, corner geometry, and typography. Android SystemUI and lock security remain untouched.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
