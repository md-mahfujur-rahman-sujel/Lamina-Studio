package org.lamina.android.ui.screens

import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.decode.SvgDecoder
import coil.request.ImageRequest
import org.lamina.android.core.designsystem.AmberWarning
import org.lamina.android.core.designsystem.CrimsonDanger
import org.lamina.android.core.designsystem.EmeraldSuccess
import org.lamina.android.core.designsystem.LaminaGlassCard
import org.lamina.android.core.designsystem.LaminaInfoBanner
import org.lamina.android.core.designsystem.LaminaStatusPill
import org.lamina.android.core.designsystem.LaminaTopBar
import org.lamina.android.core.model.ActiveThemeApplicationState
import org.lamina.android.core.model.BackupRecord
import org.lamina.android.core.model.CompatibilityStatus
import org.lamina.android.core.model.DeviceCapabilityFeature
import org.lamina.android.core.model.DeviceCompatibilityReport
import org.lamina.android.core.model.DeviceIntelligenceReport
import org.lamina.android.core.model.FeatureSupportState
import org.lamina.android.core.model.InstalledSystemModificationRecord
import org.lamina.android.core.model.InstalledTheme
import org.lamina.android.core.model.ModificationPlan
import org.lamina.android.core.model.OperationLogEntry
import org.lamina.android.core.model.PreModificationValidationResult
import org.lamina.android.core.model.RootAuditLogEntry
import org.lamina.android.core.model.RootAuthorizationState
import org.lamina.android.core.model.RootCapabilityReport
import org.lamina.android.core.model.RootEnvironmentType
import org.lamina.android.core.model.RootStudioState
import org.lamina.android.core.model.SystemModificationCategory
import org.lamina.android.core.model.WallpaperApplyTarget
import org.lamina.android.core.model.WallpaperCropMode
import org.lamina.android.core.model.WallpaperResolutionCap
import org.lamina.android.core.rootruntime.TrustedRootPublisher
import org.lamina.android.core.themeengine.IconCoverageReport
import org.lamina.android.core.themeengine.FavoriteWallpaper
import org.lamina.android.core.themeengine.ThemeAssetResolver
import org.lamina.android.ui.LaminaUiState
import java.io.File
import kotlin.math.roundToInt

private val studioAccentPresets = listOf(
    null to "Theme Default",
    "#007AFF" to "Cobalt",
    "#38BDF8" to "Cyan",
    "#10B981" to "Emerald",
    "#D97706" to "Bronze",
    "#EC4899" to "Rose",
)

// 7. Customization Studio
@Composable
fun CustomizationStudioScreen(
    theme: InstalledTheme?,
    themeAppState: ActiveThemeApplicationState = ActiveThemeApplicationState(),
    onSaveCustomization: (InstalledTheme) -> Unit,
    onApplyThemeToLauncher: (String) -> Unit = {},
    onAccentOverrideChange: (String?) -> Unit = {},
    onDynamicAccentChange: (Boolean) -> Unit = {},
    onReducedEffectsChange: (Boolean) -> Unit = {},
    onAdaptiveIconBgChange: (Boolean, String?) -> Unit = { _, _ -> },
    onOpenTypography: () -> Unit,
    onOpenWallpapers: () -> Unit,
    onOpenIcons: () -> Unit,
    onOpenPreview: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        LaminaTopBar(
            title = "Customization Studio",
            actions = { TextButton(onClick = onOpenPreview) { Text("Preview") } },
        )

        if (theme == null) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("No active theme selected.", style = MaterialTheme.typography.titleMedium)
            }
            return
        }

        var glassOpacity by remember(theme.packageId) { mutableFloatStateOf(theme.surfaceConfig.glassOpacity) }
        var curvature by remember(theme.packageId) { mutableIntStateOf(theme.launcherConfig.squircleCurvature) }
        var gridCols by remember(theme.packageId) { mutableIntStateOf(theme.launcherConfig.gridColumns) }
        var stiffness by remember(theme.packageId) { mutableFloatStateOf(theme.animationConfig.stiffness) }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onOpenTypography, modifier = Modifier.weight(1f)) { Text("Typography") }
                    OutlinedButton(onClick = onOpenWallpapers, modifier = Modifier.weight(1f)) { Text("Wallpapers") }
                    OutlinedButton(onClick = onOpenIcons, modifier = Modifier.weight(1f)) { Text("Icons") }
                }
            }

            item {
                LaminaGlassCard {
                    Text("Active Profile: ${theme.name}", style = MaterialTheme.typography.titleMedium)
                    Text("Glass Surface Opacity (${(glassOpacity * 100).roundToInt()}%)")
                    Slider(
                        value = glassOpacity,
                        onValueChange = { glassOpacity = it },
                        valueRange = 0.30f..0.95f,
                    )
                    Text("Icon Squircle Curvature (${curvature}%)")
                    Slider(
                        value = curvature.toFloat(),
                        onValueChange = { curvature = it.roundToInt() },
                        valueRange = 14f..50f,
                    )
                    Text("Spring Stiffness (${stiffness.roundToInt()})")
                    Slider(
                        value = stiffness,
                        onValueChange = { stiffness = it },
                        valueRange = 180f..520f,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = gridCols == 4,
                            onClick = { gridCols = 4 },
                            label = { Text("4 Columns") },
                        )
                        FilterChip(
                            selected = gridCols == 5,
                            onClick = { gridCols = 5 },
                            label = { Text("5 Columns") },
                        )
                    }
                    Button(
                        onClick = {
                            onSaveCustomization(
                                theme.copy(
                                    launcherConfig = theme.launcherConfig.copy(
                                        gridColumns = gridCols,
                                        squircleCurvature = curvature,
                                    ),
                                    surfaceConfig = theme.surfaceConfig.copy(glassOpacity = glassOpacity),
                                    animationConfig = theme.animationConfig.copy(stiffness = stiffness),
                                ),
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Save Overrides to Room")
                    }
                    OutlinedButton(
                        onClick = { onApplyThemeToLauncher(theme.packageId) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Apply Profile to Native Launcher")
                    }
                }
            }

            item {
                LaminaGlassCard {
                    Text("Live Launcher Accent & Effects", style = MaterialTheme.typography.titleMedium)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Dynamic System Accent (Material You)")
                            Switch(
                                checked = themeAppState.useDynamicSystemAccent,
                                onCheckedChange = onDynamicAccentChange,
                            )
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(studioAccentPresets) { (hex, label) ->
                            FilterChip(
                                selected = themeAppState.userAccentOverrideHex == hex && !themeAppState.useDynamicSystemAccent,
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
                            Text("Reduced Visual Effects Mode")
                            Text(
                                "Disables backdrop blur & elevation shadows for higher performance",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = themeAppState.reducedEffectsMode,
                            onCheckedChange = onReducedEffectsChange,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Adaptive Icon Background Plates")
                        Switch(
                            checked = themeAppState.adaptiveIconBackgroundEnabled,
                            onCheckedChange = { enabled -> onAdaptiveIconBgChange(enabled, null) },
                        )
                    }
                }
            }
        }
    }
}

// 8. Typography
@Composable
fun TypographyScreen(
    theme: InstalledTheme?,
    onBack: () -> Unit,
    onSaveCustomization: (InstalledTheme) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        LaminaTopBar(title = "Typography", onBack = onBack)

        if (theme == null) return

        var scale by remember(theme.packageId) { mutableFloatStateOf(theme.typographyConfig.scale) }
        var tabular by remember(theme.packageId) { mutableStateOf(theme.typographyConfig.tabularNumerals) }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                LaminaInfoBanner(
                    title = "Lamina Scope Only (Non-Root)",
                    body = "Validated .ttf/.otf typefaces apply cleanly across Lamina Launcher labels, folders, drawer, and preview. Android system-wide UI fonts remain untouched without root.",
                )
            }

            item {
                LaminaGlassCard {
                    Text(theme.fontDescriptor.displayName, style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Category: ${theme.fontDescriptor.category} · Android fallback: ${theme.fontDescriptor.androidFallbackFamily}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = when {
                            theme.fontCompatibilityNote.isNotBlank() -> theme.fontCompatibilityNote
                            else -> theme.bundledFontPath?.let { path ->
                                if (theme.fontRenderableOnAndroid) {
                                    "Validated TTF/OTF font bundled at: ${File(path).name}"
                                } else {
                                    "Font container (${File(path).name}) uses Android family fallback inside Lamina."
                                }
                            } ?: theme.fontDescriptor.licenseNote.ifBlank {
                                "No TTF/OTF binary bundled; Lamina Launcher and Preview use Android system family fallback."
                            }
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (theme.fontRenderableOnAndroid) EmeraldSuccess else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            item {
                LaminaGlassCard {
                    Text("Label Scale (${String.format(java.util.Locale.US, "%.2fx", scale)})")
                    Slider(
                        value = scale,
                        onValueChange = { scale = it },
                        valueRange = 0.85f..1.25f,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Tabular Clock Numerals")
                        Switch(checked = tabular, onCheckedChange = { tabular = it })
                    }
                    Button(
                        onClick = {
                            onSaveCustomization(
                                theme.copy(
                                    typographyConfig = theme.typographyConfig.copy(
                                        scale = scale,
                                        tabularNumerals = tabular,
                                    ),
                                ),
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Save Typography Profile")
                    }
                }
            }
        }
    }
}

// 9. Wallpapers (Target, Crop Mode, Resolution Cap, Real WallpaperManager Application & Clear)
@Composable
fun WallpapersScreen(
    theme: InstalledTheme?,
    themeAppState: ActiveThemeApplicationState = ActiveThemeApplicationState(),
    onBack: () -> Unit,
    onApplyWallpaper: (InstalledTheme, WallpaperApplyTarget, WallpaperCropMode, WallpaperResolutionCap) -> Unit,
    onClearSystemWallpaper: (WallpaperApplyTarget) -> Unit = {},
    favorites: List<FavoriteWallpaper> = emptyList(),
    favoriteFileResolver: (FavoriteWallpaper) -> File? = { null },
    onImportFavorite: (Uri) -> Unit = {},
    onApplyFavorite: (FavoriteWallpaper, WallpaperApplyTarget, WallpaperCropMode, WallpaperResolutionCap) -> Unit =
        { _, _, _, _ -> },
    onDeleteFavorite: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val favoritePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) onImportFavorite(uri)
    }
    var pendingDelete by remember { mutableStateOf<FavoriteWallpaper?>(null) }
    Column(modifier = Modifier.fillMaxSize()) {
        LaminaTopBar(title = "Wallpapers", onBack = onBack)

        if (theme == null) return

        var target by remember { mutableStateOf(WallpaperApplyTarget.HOME) }
        var cropMode by remember { mutableStateOf(themeAppState.wallpaperCropMode) }
        var resolutionCap by remember { mutableStateOf(themeAppState.wallpaperResolutionCap) }

        val homeFile = ThemeAssetResolver.resolveHomeWallpaperFile(theme)
        val lockFile = ThemeAssetResolver.resolveLockWallpaperFile(theme)
        val previewFile = if (target == WallpaperApplyTarget.LOCK && lockFile != null) lockFile else homeFile

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                LaminaGlassCard {
                    Text("Theme Wallpaper Preview", style = MaterialTheme.typography.titleMedium)
                    if (previewFile != null) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(previewFile)
                                    .decoderFactory(SvgDecoder.Factory())
                                    .build(),
                                contentDescription = "Wallpaper asset",
                                contentScale = if (cropMode == WallpaperCropMode.FIT_CENTER) ContentScale.Fit else ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        Text("Asset file: ${previewFile.name}", style = MaterialTheme.typography.labelMedium)
                        val isRaster = ThemeAssetResolver.isRasterWallpaperFile(previewFile)
                        Text(
                            text = if (isRaster) {
                                "Raster format supported by Android WallpaperManager (Home, Lock, or Both)."
                            } else {
                                "Vector SVG renders in Lamina Launcher backdrop only; Android WallpaperManager requires raster .jpg/.png/.webp."
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isRaster) EmeraldSuccess else AmberWarning,
                        )
                    } else {
                        Text(
                            "Sample profile uses an in-app gradient backdrop inside Lamina Launcher. Import a Standard Theme Package .zip with raster assets to apply to Android WallpaperManager.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }

            item {
                LaminaGlassCard {
                    Text("Wallpaper Target", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WallpaperApplyTarget.entries.forEach { t ->
                            FilterChip(
                                selected = target == t,
                                onClick = { target = t },
                                label = { Text(t.label) },
                            )
                        }
                    }

                    Text("Cropping & Fit Mode", style = MaterialTheme.typography.titleMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(WallpaperCropMode.entries) { mode ->
                            FilterChip(
                                selected = cropMode == mode,
                                onClick = { cropMode = mode },
                                label = { Text(mode.label) },
                            )
                        }
                    }

                    Text("Resolution Cap", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WallpaperResolutionCap.entries.forEach { cap ->
                            FilterChip(
                                selected = resolutionCap == cap,
                                onClick = { resolutionCap = cap },
                                label = { Text(cap.label) },
                            )
                        }
                    }

                    Button(
                        onClick = { onApplyWallpaper(theme, target, cropMode, resolutionCap) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Apply ${target.label} via WallpaperManager")
                    }

                    OutlinedButton(
                        onClick = { onClearSystemWallpaper(target) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Reset ${target.label} to OS Default (WallpaperManager.clear)")
                    }
                }
            }

            item {
                LaminaGlassCard {
                    Text("My Favorite Wallpapers", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Upload JPEG, PNG or WebP images (up to 25 MB each). Lamina keeps a private copy, so you can delete the original. Apply a favorite with the target, crop and resolution options above; it is applied through Android WallpaperManager only.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(
                        onClick = { favoritePicker.launch(arrayOf("image/jpeg", "image/png", "image/webp")) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Upload wallpaper")
                    }
                    if (favorites.isEmpty()) {
                        Text("No favorite wallpapers saved yet.", style = MaterialTheme.typography.labelMedium)
                    } else {
                        Text("${favorites.size} saved", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            items(favorites.chunked(2), key = { row -> row.first().id }) { rowItems ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    rowItems.forEach { fav ->
                        FavoriteWallpaperCard(
                            wallpaper = fav,
                            file = remember(fav.id) { favoriteFileResolver(fav) },
                            applyLabel = "Apply to ${target.label}",
                            onApply = { onApplyFavorite(fav, target, cropMode, resolutionCap) },
                            onDelete = { pendingDelete = fav },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (rowItems.size == 1) Spacer(modifier = Modifier.weight(1f))
                }
            }
        }

        pendingDelete?.let { fav ->
            AlertDialog(
                onDismissRequest = { pendingDelete = null },
                title = { Text("Remove favorite wallpaper?") },
                text = {
                    Text("\"${fav.displayName}\" will be deleted from Lamina's storage. Your current Android wallpaper is not changed.")
                },
                confirmButton = {
                    TextButton(onClick = {
                        onDeleteFavorite(fav.id)
                        pendingDelete = null
                    }) { Text("Remove") }
                },
                dismissButton = {
                    TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
                },
            )
        }
    }
}

@Composable
private fun FavoriteWallpaperCard(
    wallpaper: FavoriteWallpaper,
    file: File?,
    applyLabel: String,
    onApply: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(modifier = modifier, shape = RoundedCornerShape(16.dp), tonalElevation = 2.dp) {
        Column(
            modifier = Modifier.padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp),
                shape = RoundedCornerShape(12.dp),
            ) {
                if (file != null) {
                    AsyncImage(
                        model = file,
                        contentDescription = "Favorite wallpaper ${wallpaper.displayName}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Text("File missing", style = MaterialTheme.typography.labelMedium, color = AmberWarning)
                    }
                }
            }
            Text(
                wallpaper.displayName,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${wallpaper.width}×${wallpaper.height} · ${wallpaper.format.uppercase()}",
                style = MaterialTheme.typography.labelMedium,
            )
            Button(onClick = onApply, enabled = file != null, modifier = Modifier.fillMaxWidth()) {
                Text(applyLabel)
            }
            TextButton(onClick = onDelete, modifier = Modifier.fillMaxWidth()) {
                Text("Remove", color = CrimsonDanger)
            }
        }
    }
}

// 10. Icons & Coverage Report
@Composable
fun IconsScreen(
    theme: InstalledTheme?,
    iconCoverage: IconCoverageReport? = null,
    onBack: () -> Unit,
    onSaveCustomization: (InstalledTheme) -> Unit,
) {
    val context = LocalContext.current
    Column(modifier = Modifier.fillMaxSize()) {
        LaminaTopBar(title = "Icons & Surface Geometry", onBack = onBack)

        if (theme == null) return

        var showLabels by remember(theme.packageId) { mutableStateOf(theme.launcherConfig.showIconLabels) }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                LaminaInfoBanner(
                    title = "Launcher Icon Scope",
                    body = "Custom icon packs and per-app overrides apply inside Lamina Launcher's Home pages, Dock, Folders, and App Library. Third-party app internal UI and SystemUI icons remain untouched.",
                )
            }

            item {
                LaminaGlassCard {
                    Text("Pack Style: ${theme.iconPackConfig.packStyle}", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Mask: ${theme.iconPackConfig.maskShape} · Curvature: ${theme.launcherConfig.squircleCurvature}% · ${theme.iconPackConfig.icons.size} icons indexed",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (iconCoverage != null) {
                        Text(
                            text = "Launcher Coverage: ${iconCoverage.effectiveMappedCount}/${iconCoverage.totalDiscoveredApps} mapped (${iconCoverage.autoMatchedCount} auto-matched, ${iconCoverage.manualOverrideCount} manual override(s))",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Show Launcher Icon Labels")
                        Switch(
                            checked = showLabels,
                            onCheckedChange = {
                                showLabels = it
                                onSaveCustomization(
                                    theme.copy(launcherConfig = theme.launcherConfig.copy(showIconLabels = it)),
                                )
                            },
                        )
                    }
                }
            }

            item {
                LaminaGlassCard {
                    Text("Indexed Package Icons", style = MaterialTheme.typography.titleMedium)
                    Box(modifier = Modifier.height(220.dp)) {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(4),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(theme.iconPackConfig.icons) { iconSpec ->
                                val iconFile = ThemeAssetResolver.resolveIconAssetFile(theme, iconSpec.asset)

                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Surface(
                                        modifier = Modifier.size(48.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                    ) {
                                        if (iconFile != null) {
                                            AsyncImage(
                                                model = ImageRequest.Builder(context)
                                                    .data(iconFile)
                                                    .decoderFactory(SvgDecoder.Factory())
                                                    .build(),
                                                contentDescription = iconSpec.label,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        } else {
                                            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                                Text(iconSpec.label.take(1), fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                    Text(iconSpec.label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }

            if (iconCoverage != null && iconCoverage.unmappedApps.isNotEmpty()) {
                item {
                    LaminaGlassCard {
                        Text(
                            "Missing Icon Report (${iconCoverage.unmappedApps.size} Unmapped Apps)",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            "These installed apps currently use their real Android icon inside Lamina Launcher. Long-press any icon on Home or App Library to assign a manual theme icon override.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        iconCoverage.unmappedApps.take(15).forEach { app ->
                            Text(
                                text = "• ${app.label} (${app.packageName})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

// 11. Device Compatibility & Phase 5 OEM Intelligence Engine
@Composable
fun DeviceCompatibilityScreen(
    report: DeviceCompatibilityReport?,
    activeTheme: InstalledTheme?,
    onOpenRootStudio: () -> Unit,
    deviceIntelligence: DeviceIntelligenceReport? = null,
    capabilityValidationPreview: PreModificationValidationResult? = null,
    exportedTestReportJson: String? = null,
    onAcknowledgeFirmwareUpdate: () -> Unit = {},
    onExportTestReport: () -> Unit = {},
    onDismissTestReport: () -> Unit = {},
    onPreviewNineStepCheck: (SystemModificationCategory) -> Unit = {},
    onDismissValidationPreview: () -> Unit = {},
    onRecordDeviceVerification: (String, FeatureSupportState, String) -> Unit = { _, _, _ -> },
) {
    var verifyDialogFeature by remember { mutableStateOf<DeviceCapabilityFeature?>(null) }
    var verifyNotes by remember { mutableStateOf("") }
    var verifyState by remember { mutableStateOf(FeatureSupportState.SUPPORTED) }

    Column(modifier = Modifier.fillMaxSize()) {
        LaminaTopBar(
            title = "Device Intelligence",
            actions = { TextButton(onClick = onOpenRootStudio) { Text("Root Studio") } },
        )

        if (report == null) return

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (deviceIntelligence?.updateMonitor?.firmwareChanged == true) {
                item {
                    LaminaInfoBanner(
                        title = "OTA Firmware Update Detected",
                        body = deviceIntelligence.updateMonitor.warningMessage
                            ?: "Build fingerprint changed; prior tested system modifications are blocked until revalidated. Theme configuration preserved.",
                        accentColor = AmberWarning,
                    )
                    Spacer(Modifier.height(6.dp))
                    Button(
                        onClick = onAcknowledgeFirmwareUpdate,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Acknowledge Baseline & Keep User Config")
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
                        Text("Hardware & Build API", style = MaterialTheme.typography.titleMedium)
                        LaminaStatusPill(
                            text = deviceIntelligence?.oemProfile?.oemFamily?.displayName ?: "Actual android.os.Build",
                            containerColor = EmeraldSuccess.copy(alpha = 0.16f),
                            contentColor = EmeraldSuccess,
                        )
                    }
                    val profile = deviceIntelligence?.profile
                    if (profile != null) {
                        Text("${profile.manufacturer} (${profile.brand}) · ${profile.model} [${profile.deviceName}]")
                        Text("Android ${profile.androidRelease} (API ${profile.apiLevel}) · Patch ${profile.securityPatch}")
                        Text("OEM Software: ${deviceIntelligence.oemProfile.detectedOemVersion} · Build ${profile.buildId}")
                        Text(
                            "Display: ${profile.display.widthPx}x${profile.display.heightPx} @ ${profile.display.densityDpi}dpi (${profile.display.refreshRateHz.roundToInt()}Hz) · ${profile.hardwareFeatures.size} system features",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text("Manufacturer: ${report.deviceInfo.manufacturer}")
                        Text("Model: ${report.deviceInfo.model}")
                        Text("Android: ${report.deviceInfo.androidVersionRelease} (API ${report.deviceInfo.apiLevel})")
                    }
                    Text(
                        "Fingerprint: ${report.deviceInfo.buildFingerprint}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (activeTheme != null) {
                        Text(
                            text = if (report.apiCompatible) {
                                "Compatible with active theme API requirement (API ${activeTheme.minimumAndroidApi}+)."
                            } else {
                                "Warning: Active theme declares API ${activeTheme.minimumAndroidApi}+ (device is API ${report.deviceInfo.apiLevel})."
                            },
                            color = if (report.apiCompatible) EmeraldSuccess else AmberWarning,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }

            if (deviceIntelligence != null) {
                item {
                    LaminaGlassCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("OEM Compatibility Adapter", style = MaterialTheme.typography.titleMedium)
                            LaminaStatusPill(
                                text = if (deviceIntelligence.oemProfile.exactBuildMatched) "Exact Build Match" else "Unverified Build",
                                containerColor = if (deviceIntelligence.oemProfile.exactBuildMatched) {
                                    EmeraldSuccess.copy(alpha = 0.16f)
                                } else {
                                    AmberWarning.copy(alpha = 0.16f)
                                },
                                contentColor = if (deviceIntelligence.oemProfile.exactBuildMatched) EmeraldSuccess else AmberWarning,
                            )
                        }
                        Text(deviceIntelligence.oemProfile.adapterName, style = MaterialTheme.typography.titleSmall)
                        Text(
                            deviceIntelligence.oemProfile.oemRestrictionsSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { onPreviewNineStepCheck(SystemModificationCategory.SYSTEM_FONT) },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("9-Step Gate Check")
                            }
                            OutlinedButton(
                                onClick = onExportTestReport,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Export Test Report")
                            }
                        }
                    }
                }

                items(deviceIntelligence.oemProfile.featureAssessments, key = { it.feature.id }) { assessment ->
                    val (bg, fg) = when (assessment.state) {
                        FeatureSupportState.SUPPORTED -> EmeraldSuccess.copy(alpha = 0.16f) to EmeraldSuccess
                        FeatureSupportState.UNSUPPORTED -> CrimsonDanger.copy(alpha = 0.16f) to CrimsonDanger
                        FeatureSupportState.PARTIALLY_SUPPORTED,
                        FeatureSupportState.REQUIRES_ROOT,
                        FeatureSupportState.REQUIRES_USER_PERMISSION,
                        FeatureSupportState.REQUIRES_SPECIFIC_FIRMWARE,
                        -> AmberWarning.copy(alpha = 0.16f) to AmberWarning
                        FeatureSupportState.UNVERIFIED,
                        FeatureSupportState.UNKNOWN,
                        -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    LaminaGlassCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(assessment.feature.displayName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            LaminaStatusPill(text = assessment.state.label, containerColor = bg, contentColor = fg)
                        }
                        Text("Verification Tier: ${assessment.verificationTier.label}", style = MaterialTheme.typography.labelMedium)
                        Text(assessment.rationale, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (assessment.requiredAction.isNotBlank()) {
                            Text("Action: ${assessment.requiredAction}", style = MaterialTheme.typography.labelSmall)
                        }
                        TextButton(
                            onClick = {
                                verifyDialogFeature = assessment.feature
                                verifyState = FeatureSupportState.SUPPORTED
                                verifyNotes = ""
                            },
                        ) {
                            Text("Log On-Device Test Result")
                        }
                    }
                }
            }

            items(report.items, key = { it.id }) { item ->
                val (bg, fg) = when (item.status) {
                    CompatibilityStatus.SUPPORTED -> EmeraldSuccess.copy(alpha = 0.16f) to EmeraldSuccess
                    CompatibilityStatus.UNSUPPORTED -> CrimsonDanger.copy(alpha = 0.16f) to CrimsonDanger
                    CompatibilityStatus.REQUIRES_ROOT, CompatibilityStatus.REQUIRES_PERMISSION -> AmberWarning.copy(alpha = 0.16f) to AmberWarning
                    else -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
                }

                LaminaGlassCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(item.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        LaminaStatusPill(text = item.status.label, containerColor = bg, contentColor = fg)
                    }
                    Text("${item.scope} · Tier: ${item.verificationTier.label}", style = MaterialTheme.typography.labelMedium)
                    Text(item.explanation, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    capabilityValidationPreview?.let { preview ->
        AlertDialog(
            onDismissRequest = onDismissValidationPreview,
            title = { Text("9-Step Pre-Modification Gate") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        "Resolved State: ${preview.resolvedState.label}",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (preview.allowedToConfirm) EmeraldSuccess else CrimsonDanger,
                    )
                    preview.steps.forEach { step ->
                        Text(
                            "${step.stepNumber}. [${if (step.passed) "PASS" else "BLOCK"}] ${step.title}: ${step.detail}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismissValidationPreview) { Text("Close") }
            },
        )
    }

    exportedTestReportJson?.let { jsonText ->
        AlertDialog(
            onDismissRequest = onDismissTestReport,
            title = { Text("Device Compatibility Test Report") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        jsonText,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = onDismissTestReport) { Text("Done") }
            },
        )
    }

    verifyDialogFeature?.let { feature ->
        AlertDialog(
            onDismissRequest = { verifyDialogFeature = null },
            title = { Text("Record Verified Build Result") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Record an observed hardware test for ${feature.displayName} on this exact firmware fingerprint.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(
                            listOf(
                                FeatureSupportState.SUPPORTED,
                                FeatureSupportState.PARTIALLY_SUPPORTED,
                                FeatureSupportState.UNSUPPORTED,
                            ),
                        ) { candidate ->
                            FilterChip(
                                selected = verifyState == candidate,
                                onClick = { verifyState = candidate },
                                label = { Text(candidate.label) },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = verifyNotes,
                        onValueChange = { verifyNotes = it },
                        label = { Text("Observed notes / limitations") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRecordDeviceVerification(feature.id, verifyState, verifyNotes)
                        verifyDialogFeature = null
                    },
                ) {
                    Text("Save Build Record")
                }
            },
            dismissButton = {
                TextButton(onClick = { verifyDialogFeature = null }) { Text("Cancel") }
            },
        )
    }
}

// 12. Root Studio (Phase 4A/4B Safe Root Integration & Declarative Customization)
@Composable
fun RootStudioScreen(
    rootStudioState: RootStudioState?,
    logs: List<OperationLogEntry>,
    onBack: () -> Unit,
    onOpenBackup: () -> Unit,
    capabilityReport: RootCapabilityReport? = rootStudioState?.capabilityReport,
    authorizationState: RootAuthorizationState = RootAuthorizationState.UNCHECKED,
    installedModifications: List<InstalledSystemModificationRecord> = rootStudioState?.installedModifications.orEmpty(),
    rootAuditLogs: List<RootAuditLogEntry> = rootStudioState?.auditLogs.orEmpty(),
    activePlan: ModificationPlan? = null,
    trustedPublishers: List<TrustedRootPublisher> = emptyList(),
    rroSigningConfigured: Boolean = false,
    onRefreshCapabilities: () -> Unit = {},
    onRequestAuthorization: (RootEnvironmentType?) -> Unit = {},
    onRevokeAuthorization: () -> Unit = {},
    onPreviewCategoryDryRun: (SystemModificationCategory) -> Unit = {},
    onImportSignedRootPackage: (Uri) -> Unit = {},
    onRegisterTrustedPublisher: (String, String, String) -> Unit = { _, _, _ -> },
    onRemoveTrustedPublisher: (String) -> Unit = {},
    onConfigureRroSigning: (String, String, String) -> Unit = { _, _, _ -> },
    onDismissPlan: () -> Unit = {},
    onConfirmExecutePlan: (ModificationPlan) -> Unit = {},
    onToggleModEnabled: (String, Boolean) -> Unit = { _, _ -> },
    onRollbackMod: (String) -> Unit = {},
) {
    val rootPkgPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) onImportSignedRootPackage(uri)
    }
    var showPublisherDialog by remember { mutableStateOf(false) }
    var showRroKeystoreDialog by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        LaminaTopBar(title = "Root Studio", onBack = onBack)

        if (rootStudioState == null) return

        val isAuthorized = authorizationState == RootAuthorizationState.GRANTED

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                LaminaInfoBanner(
                    title = if (isAuthorized) {
                        "Explicit Root Session Active"
                    } else {
                        "Safe Read-Only Root Inspection"
                    },
                    body = rootStudioState.phaseNotice,
                    accentColor = if (isAuthorized) EmeraldSuccess else AmberWarning,
                )
            }

            item {
                LaminaGlassCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Root Capability & Authorization", style = MaterialTheme.typography.titleMedium)
                        LaminaStatusPill(
                            text = authorizationState.label,
                            containerColor = if (isAuthorized) {
                                EmeraldSuccess.copy(alpha = 0.16f)
                            } else {
                                AmberWarning.copy(alpha = 0.16f)
                            },
                            contentColor = if (isAuthorized) EmeraldSuccess else AmberWarning,
                        )
                    }
                    val report = capabilityReport
                    if (report != null) {
                        Text(
                            "Binary: ${if (report.rootBinaryAvailable) report.rootBinaryPath ?: "Detected" else "Not found"}",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            "Primary Manager: ${report.primaryManager.displayName}" +
                                (report.managerVersion?.let { " ($it)" } ?: ""),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            "Device: ${report.deviceManufacturer} ${report.deviceModel} · API ${report.apiLevel}",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            "Fingerprint: ${report.buildFingerprint}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("SELinux:", style = MaterialTheme.typography.labelMedium)
                            LaminaStatusPill(
                                text = report.seLinuxMode.label,
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            "Safety: SELinux, Verified Boot, and Lock Screen / Biometrics are never disabled or altered.",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(
                            "Detected Environment: ${rootStudioState.rootEnvironment.displayName}",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    Text("Backup Status: ${rootStudioState.backupReadinessSummary}", style = MaterialTheme.typography.bodyMedium)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = onRefreshCapabilities,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Refresh Scan")
                        }
                        if (isAuthorized) {
                            OutlinedButton(
                                onClick = onRevokeAuthorization,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Revoke Session")
                            }
                        } else {
                            Button(
                                onClick = {
                                    onRequestAuthorization(capabilityReport?.primaryManager?.takeIf { it != RootEnvironmentType.NONE })
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Request Root")
                            }
                        }
                    }
                    OutlinedButton(onClick = onOpenBackup, modifier = Modifier.fillMaxWidth()) {
                        Text("Manage Local App Snapshots")
                    }
                }
            }

            item {
                LaminaGlassCard {
                    Text("Signed Package Import & RRO Toolchain", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Import a cryptographically signed declarative root package (.zip) or pin trusted ECDSA publisher keys. RRO APK compilation requires on-device aapt2, apksigner, and a configured signing keystore.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = if (rroSigningConfigured) {
                            "RRO Signing Keystore: Configured"
                        } else {
                            "RRO Signing Keystore: Not configured (RRO compilation blocked)"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (rroSigningConfigured) EmeraldSuccess else AmberWarning,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { rootPkgPicker.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Import Signed ZIP")
                        }
                        OutlinedButton(
                            onClick = { showRroKeystoreDialog = true },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("RRO Keystore")
                        }
                    }
                    OutlinedButton(
                        onClick = { showPublisherDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Pin Trusted Publisher Key (${trustedPublishers.size} pinned)")
                    }
                    trustedPublishers.forEach { pub ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "${pub.publisherName} (${pub.sourceId})",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { onRemoveTrustedPublisher(pub.sourceId) }) {
                                Text("Remove")
                            }
                        }
                    }
                }
            }

            if (capabilityReport != null && capabilityReport.adapterReports.isNotEmpty()) {
                item {
                    LaminaGlassCard {
                        Text("Root Ecosystem Adapters", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Magisk, KernelSU, and APatch are evaluated independently.",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        capabilityReport.adapterReports.forEach { adapter ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        adapter.adapterName,
                                        style = MaterialTheme.typography.titleSmall,
                                        modifier = Modifier.weight(1f),
                                    )
                                    LaminaStatusPill(
                                        text = if (adapter.detected) {
                                            adapter.versionLabel ?: "Detected"
                                        } else {
                                            "Not Detected"
                                        },
                                        containerColor = if (adapter.detected) {
                                            EmeraldSuccess.copy(alpha = 0.16f)
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant
                                        },
                                        contentColor = if (adapter.detected) {
                                            EmeraldSuccess
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }
                                Text(
                                    "Module Path: ${adapter.moduleBasePath} · Auth: ${adapter.authorizationMechanism}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(adapter.compatibilitySummary, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }

            item {
                LaminaGlassCard {
                    Text("Declarative Modification Categories", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Inspect dry-run compatibility, cryptographic signature trust, conflicts, and rollback readiness before applying any systemless module. Third-party internal app icons remain unsupported.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SystemModificationCategory.entries.forEach { category ->
                        val supported = capabilityReport?.supportedCategories?.contains(category) == true
                        val blockedReason = capabilityReport?.blockedCategories?.get(category)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(category.label, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = if (supported) {
                                        "Capability present — run dry-run check"
                                    } else {
                                        blockedReason ?: "Requires compatible root & verified package"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (supported) EmeraldSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            OutlinedButton(onClick = { onPreviewCategoryDryRun(category) }) {
                                Text("Dry-Run")
                            }
                        }
                    }
                }
            }

            item {
                LaminaGlassCard {
                    Text("Installed System Modifications & Rollback", style = MaterialTheme.typography.titleMedium)
                    if (installedModifications.isEmpty()) {
                        Text(
                            "No root-powered modifications are currently installed.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        installedModifications.forEach { mod ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${mod.name} (v${mod.version})", style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            "${mod.category.label} · ${mod.rootEnvironment.displayName}" +
                                                if (mod.verifiedPostInstall) " · Verified" else " · Unverified",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Switch(
                                        checked = mod.enabled,
                                        onCheckedChange = { onToggleModEnabled(mod.modificationId, it) },
                                    )
                                }
                                if (mod.recoveryInstructions.isNotBlank()) {
                                    Text(
                                        "Recovery: ${mod.recoveryInstructions}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                OutlinedButton(
                                    onClick = { onRollbackMod(mod.modificationId) },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Rollback & Remove")
                                }
                            }
                        }
                    }
                }
            }

            items(rootStudioState.categories, key = { it.id }) { cat ->
                LaminaGlassCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(cat.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        LaminaStatusPill(
                            text = cat.phaseStatus,
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(cat.summary, style = MaterialTheme.typography.bodyMedium)
                    Text("Policy: ${cat.safetyPolicy}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            item {
                LaminaGlassCard {
                    Text("Root Audit Log", style = MaterialTheme.typography.titleMedium)
                    if (rootAuditLogs.isEmpty()) {
                        Text("No root audit entries recorded yet.", style = MaterialTheme.typography.bodyMedium)
                    } else {
                        rootAuditLogs.take(10).forEach { entry ->
                            Text(
                                "[${if (entry.dryRun) "DRY-RUN" else "LIVE"}] ${entry.action} (${entry.targetId}) -> ${entry.outcome} (exit=${entry.exitCode ?: "-"}): ${entry.detail}",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (entry.outcome.contains("FAIL") || entry.outcome.contains("BLOCKED") || entry.outcome.contains("DENIED")) {
                                    CrimsonDanger
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                }
            }

            item {
                LaminaGlassCard {
                    Text("Application Runtime History", style = MaterialTheme.typography.titleMedium)
                    if (logs.isEmpty()) {
                        Text("No operations recorded.", style = MaterialTheme.typography.bodyMedium)
                    } else {
                        logs.take(6).forEach { log ->
                            Text("[${log.category}] ${log.message}", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }

    if (activePlan != null) {
        AlertDialog(
            onDismissRequest = onDismissPlan,
            title = { Text("Dry-Run Plan & Confirmation") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "${activePlan.manifest.name} (${activePlan.manifest.category.label})",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(activePlan.riskAndEffectSummary, style = MaterialTheme.typography.bodySmall)
                    Text(
                        "Trust & Signature: ${activePlan.trustResult.identityNote}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (activePlan.trustResult.trusted) EmeraldSuccess else CrimsonDanger,
                    )
                    Text(
                        "Compatibility: ${activePlan.compatibilityResult.summary}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (activePlan.compatibilityResult.compatible) EmeraldSuccess else AmberWarning,
                    )
                    if (activePlan.conflicts.isNotEmpty()) {
                        Text(
                            "Blocking Issues / Conflicts:\n• ${activePlan.conflicts.joinToString("\n• ")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = CrimsonDanger,
                        )
                    }
                    Text("Backup Strategy: ${activePlan.backupTargetDescription}", style = MaterialTheme.typography.labelMedium)
                    Text("Recovery: ${activePlan.recoveryInstructions}", style = MaterialTheme.typography.labelMedium)
                    Text(
                        "Dry-Run Log:\n${activePlan.dryRunLogs.joinToString("\n")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { onConfirmExecutePlan(activePlan) },
                    enabled = activePlan.executable,
                ) {
                    Text("Confirm & Apply")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissPlan) {
                    Text("Cancel")
                }
            },
        )
    }

    if (showPublisherDialog) {
        var sourceId by remember { mutableStateOf("") }
        var publisherName by remember { mutableStateOf("") }
        var spkiBase64 by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPublisherDialog = false },
            title = { Text("Pin Trusted Root Publisher") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = sourceId,
                        onValueChange = { sourceId = it },
                        label = { Text("Source ID (e.g. lamina-official)") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = publisherName,
                        onValueChange = { publisherName = it },
                        label = { Text("Publisher Name") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = spkiBase64,
                        onValueChange = { spkiBase64 = it },
                        label = { Text("ECDSA P-256 SPKI Public Key (Base64)") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRegisterTrustedPublisher(sourceId, publisherName, spkiBase64)
                        showPublisherDialog = false
                    },
                ) {
                    Text("Pin Key")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPublisherDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showRroKeystoreDialog) {
        var ksPath by remember { mutableStateOf("") }
        var ksAlias by remember { mutableStateOf("") }
        var ksPass by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showRroKeystoreDialog = false },
            title = { Text("Configure RRO Signing Keystore") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Provide the local path to your PKCS12/JKS keystore used by apksigner to sign compiled RRO APKs.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = ksPath,
                        onValueChange = { ksPath = it },
                        label = { Text("Keystore File Path") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = ksAlias,
                        onValueChange = { ksAlias = it },
                        label = { Text("Key Alias") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = ksPass,
                        onValueChange = { ksPass = it },
                        label = { Text("Keystore Password") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onConfigureRroSigning(ksPath, ksPass, ksAlias)
                        showRroKeystoreDialog = false
                    },
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRroKeystoreDialog = false }) { Text("Cancel") }
            },
        )
    }
}

// 13. Backup and Recovery
@Composable
fun BackupRecoveryScreen(
    backups: List<BackupRecord>,
    activeTheme: InstalledTheme?,
    onBack: () -> Unit,
    onCreateSnapshot: (String) -> Unit,
    onRestoreSnapshot: (BackupRecord) -> Unit,
    onDeleteSnapshot: (String) -> Unit,
) {
    var labelInput by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize()) {
        LaminaTopBar(title = "Backup & Recovery", onBack = onBack)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                LaminaInfoBanner(
                    title = "App Configuration Snapshots",
                    body = "Snapshots preserve your active theme selection and local overrides in Room with a SHA-256 digest. They do not back up Android system partitions.",
                )
            }

            item {
                LaminaGlassCard {
                    Text(
                        "Current Active Profile: ${activeTheme?.name ?: "None"}",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    OutlinedTextField(
                        value = labelInput,
                        onValueChange = { labelInput = it },
                        label = { Text("Snapshot label") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = {
                            onCreateSnapshot(labelInput)
                            labelInput = ""
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Save SHA-256 Snapshot")
                    }
                }
            }

            items(backups, key = { it.id }) { bkp ->
                LaminaGlassCard {
                    Text(bkp.label, style = MaterialTheme.typography.titleMedium)
                    Text("Active Theme: ${bkp.activeThemeName}", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "SHA-256: ${bkp.sha256Hex.take(24)}… (verified before restore · app snapshot only)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        bkp.scopeNote,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onRestoreSnapshot(bkp) }, modifier = Modifier.weight(1f)) {
                            Text("Restore")
                        }
                        OutlinedButton(onClick = { onDeleteSnapshot(bkp.id) }, modifier = Modifier.weight(1f)) {
                            Text("Delete")
                        }
                    }
                }
            }
        }
    }
}

// 14. Settings
@Composable
fun SettingsScreen(
    state: LaminaUiState,
    onDarkModeChange: (String) -> Unit,
    onReducedTransparencyChange: (Boolean) -> Unit,
    onReducedMotionChange: (Boolean) -> Unit,
    onAutoVerifyChange: (Boolean) -> Unit,
    onClearLogs: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenRootStudio: () -> Unit,
    onOpenLauncherHome: () -> Unit = {},
    onSwitchDefaultLauncher: () -> Unit = {},
    onOpenPermissions: () -> Unit = {},
    onOpenControlCenter: () -> Unit = {},
) {
    Column(modifier = Modifier.fillMaxSize()) {
        LaminaTopBar(title = "Settings")

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                LaminaGlassCard {
                    Text("Appearance Mode", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("system" to "System", "light" to "Light", "dark" to "Dark").forEach { (id, label) ->
                            FilterChip(
                                selected = state.settings.darkModeOverride == id,
                                onClick = { onDarkModeChange(id) },
                                label = { Text(label) },
                            )
                        }
                    }
                }
            }

            item {
                LaminaGlassCard {
                    Text("Accessibility & Verification", style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Reduced Transparency")
                        Switch(
                            checked = state.settings.reducedTransparency,
                            onCheckedChange = onReducedTransparencyChange,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Reduced Motion")
                        Switch(
                            checked = state.settings.reducedMotion,
                            onCheckedChange = onReducedMotionChange,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Verify SHA-256 on Package Import")
                        Switch(
                            checked = state.settings.autoVerifySha256OnPreview,
                            onCheckedChange = onAutoVerifyChange,
                        )
                    }
                }
            }

            item {
                LaminaGlassCard {
                    Text("Private Storage & Diagnostics", style = MaterialTheme.typography.titleMedium)
                    Text("Installed Package Storage: ${state.storageBytes / 1024} KB")
                    Text("Operation Log Entries: ${state.logs.size}")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onOpenBackup, modifier = Modifier.weight(1f)) {
                            Text("Backup Center")
                        }
                        OutlinedButton(onClick = onOpenRootStudio, modifier = Modifier.weight(1f)) {
                            Text("Root Studio")
                        }
                    }
                    TextButton(onClick = onClearLogs) {
                        Text("Clear Operation Logs")
                    }
                }
            }

            item {
                LaminaGlassCard {
                    Text("Native Home Launcher", style = MaterialTheme.typography.titleMedium)
                    Text(
                        state.homeRoleStatus.statusNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(onClick = onOpenLauncherHome, modifier = Modifier.weight(1f)) {
                            Text("Launch Home")
                        }
                        OutlinedButton(onClick = onSwitchDefaultLauncher, modifier = Modifier.weight(1f)) {
                            Text("Default Apps")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = onOpenControlCenter, modifier = Modifier.weight(1f)) {
                            Text("Control Center")
                        }
                        OutlinedButton(onClick = onOpenPermissions, modifier = Modifier.weight(1f)) {
                            Text("Permissions & Tiles")
                        }
                    }
                }
            }

            item {
                LaminaGlassCard {
                    Text("About Lamina Android", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Phase 2C Widget Engine & Motion Physics + Phase 3 System UI Companion · Runtime Schema v2 · Kotlin + Jetpack Compose + Room + Hilt + DataStore.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
