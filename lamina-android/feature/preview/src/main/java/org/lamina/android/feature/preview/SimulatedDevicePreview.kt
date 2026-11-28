package org.lamina.android.feature.preview

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.decode.SvgDecoder
import coil.request.ImageRequest
import org.lamina.android.core.designsystem.AmberWarning
import org.lamina.android.core.designsystem.LaminaMotionEngine
import org.lamina.android.core.designsystem.LaminaStatusPill
import org.lamina.android.core.designsystem.LaminaVisualTokens
import org.lamina.android.core.designsystem.laminaBackdropBlur
import org.lamina.android.core.designsystem.rememberLaminaMotionProfile
import org.lamina.android.core.designsystem.rememberLaminaVisualTokens
import org.lamina.android.core.model.IconEntrySpec
import org.lamina.android.core.model.InstalledTheme
import org.lamina.android.core.model.LauncherGridConfig
import java.io.File

enum class PreviewScreenMode(val label: String) {
    HOME("Home"),
    FOLDER("Folder"),
    LOCK_SCREEN("Lock"),
}

@Composable
fun SimulatedDevicePreview(
    theme: InstalledTheme,
    gridConfig: LauncherGridConfig = LauncherGridConfig(
        gridColumns = theme.launcherConfig.gridColumns.coerceIn(4, 5),
        iconSizeDp = theme.launcherConfig.iconSizePx.coerceIn(42, 64),
        showAppLabels = theme.launcherConfig.showIconLabels,
        dockTranslucentAlpha = theme.surfaceConfig.glassOpacity,
    ),
    darkModeOverride: String = "system",
    userAccentOverrideHex: String? = null,
    useDynamicSystemAccent: Boolean = false,
    reducedTransparencyOverride: Boolean = false,
    reducedMotionOverride: Boolean = false,
    adaptiveIconBackgroundHex: String = "#1E293B",
    modifier: Modifier = Modifier,
) {
    var mode by remember { mutableStateOf(PreviewScreenMode.HOME) }
    var compareLightDark by remember { mutableStateOf(false) }
    var springExpanded by remember { mutableStateOf(false) }

    val effectiveReducedEffects = reducedTransparencyOverride
    val tokens = rememberLaminaVisualTokens(
        theme = theme,
        gridConfig = gridConfig,
        darkModeOverride = darkModeOverride,
        userAccentOverrideHex = userAccentOverrideHex,
        useDynamicSystemAccent = useDynamicSystemAccent,
        reducedEffectsMode = effectiveReducedEffects,
        adaptiveIconBackgroundHex = adaptiveIconBackgroundHex,
    )

    val motionProfile = rememberLaminaMotionProfile(
        animationConfig = theme.animationConfig,
        userPresetOverride = gridConfig.motionPreset,
        reducedMotionAccessibility = reducedMotionOverride,
    )

    val islandWidth by animateDpAsState(
        targetValue = if (springExpanded) 196.dp else 104.dp,
        animationSpec = LaminaMotionEngine.dpSpring(motionProfile),
        label = "islandSpring",
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LaminaStatusPill(
                text = "Simulated Preview — Not Live Android OS",
                containerColor = AmberWarning.copy(alpha = 0.16f),
                contentColor = AmberWarning,
            )
            TextButton(onClick = { springExpanded = !springExpanded }) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Spring")
            }
        }

        if (!tokens.bundledTypefaceLoaded && !theme.bundledFontPath.isNullOrBlank()) {
            Text(
                text = tokens.typographyScopeNote,
                style = MaterialTheme.typography.labelSmall,
                color = AmberWarning,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1f)) {
                PreviewScreenMode.entries.forEachIndexed { idx, entry ->
                    SegmentedButton(
                        selected = mode == entry && !compareLightDark,
                        onClick = {
                            compareLightDark = false
                            mode = entry
                        },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = idx,
                            count = PreviewScreenMode.entries.size,
                        ),
                    ) {
                        Text(entry.label, maxLines = 1)
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            FilterChip(
                selected = compareLightDark,
                onClick = { compareLightDark = !compareLightDark },
                leadingIcon = {
                    Icon(Icons.Rounded.Contrast, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                label = { Text("L/D") },
            )
        }

        if (compareLightDark) {
            val lightTokens = rememberLaminaVisualTokens(
                theme = theme,
                gridConfig = gridConfig,
                darkModeOverride = "light",
                userAccentOverrideHex = userAccentOverrideHex,
                useDynamicSystemAccent = useDynamicSystemAccent,
                reducedEffectsMode = effectiveReducedEffects,
                adaptiveIconBackgroundHex = adaptiveIconBackgroundHex,
            )
            val darkTokens = rememberLaminaVisualTokens(
                theme = theme,
                gridConfig = gridConfig,
                darkModeOverride = "dark",
                userAccentOverrideHex = userAccentOverrideHex,
                useDynamicSystemAccent = useDynamicSystemAccent,
                reducedEffectsMode = effectiveReducedEffects,
                adaptiveIconBackgroundHex = adaptiveIconBackgroundHex,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("Light Surface", style = MaterialTheme.typography.labelMedium)
                    SimulatedPhoneFrame(
                        theme = theme,
                        gridConfig = gridConfig,
                        tokens = lightTokens,
                        mode = PreviewScreenMode.HOME,
                        islandWidth = 76.dp,
                        onToggleSpring = { springExpanded = !springExpanded },
                        compact = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("Dark Surface", style = MaterialTheme.typography.labelMedium)
                    SimulatedPhoneFrame(
                        theme = theme,
                        gridConfig = gridConfig,
                        tokens = darkTokens,
                        mode = PreviewScreenMode.HOME,
                        islandWidth = 76.dp,
                        onToggleSpring = { springExpanded = !springExpanded },
                        compact = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        } else {
            SimulatedPhoneFrame(
                theme = theme,
                gridConfig = gridConfig,
                tokens = tokens,
                mode = mode,
                islandWidth = islandWidth,
                onToggleSpring = { springExpanded = !springExpanded },
                compact = false,
                modifier = Modifier.width(304.dp),
            )
        }
    }
}

@Composable
private fun SimulatedPhoneFrame(
    theme: InstalledTheme,
    gridConfig: LauncherGridConfig,
    tokens: LaminaVisualTokens,
    mode: PreviewScreenMode,
    islandWidth: Dp,
    onToggleSpring: () -> Unit,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    Surface(
        modifier = modifier.aspectRatio(0.49f),
        shape = RoundedCornerShape(if (compact) 28.dp else 40.dp),
        color = Color(0xFF0F172A),
        border = BorderStroke(if (compact) 3.dp else 5.dp, Color(0xFF1E293B)),
        shadowElevation = tokens.shadowElevation,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val wallpaperPath = if (mode == PreviewScreenMode.LOCK_SCREEN) {
                theme.lockWallpaperPath ?: theme.homeWallpaperPath
            } else {
                theme.homeWallpaperPath
            }
            val wallpaperFile = wallpaperPath?.let(::File)?.takeIf { it.exists() }

            if (wallpaperFile != null) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(wallpaperFile)
                        .decoderFactory(SvgDecoder.Factory())
                        .build(),
                    contentDescription = "Simulated wallpaper preview",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.linearGradient(tokens.gradientStops)),
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = if (compact) 10.dp else 16.dp, vertical = if (compact) 10.dp else 14.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                // Status + Dynamic Pill
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "9:41",
                        color = tokens.textOnWallpaper,
                        fontSize = if (compact) 9.sp else 12.sp,
                        fontWeight = tokens.displayFontWeight,
                        fontFamily = tokens.fontFamily,
                    )
                    Box(
                        modifier = Modifier
                            .width(islandWidth)
                            .height(if (compact) 16.dp else 24.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.Black)
                            .clickable(onClick = onToggleSpring),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (!compact && islandWidth > 140.dp) {
                            Text(
                                text = "${theme.animationConfig.computedMetrics.estimatedDurationMs}ms Spring",
                                color = Color.White,
                                fontSize = 10.sp,
                                maxLines = 1,
                                fontFamily = tokens.fontFamily,
                            )
                        }
                    }
                    Text(
                        text = "89%",
                        color = tokens.textOnWallpaper,
                        fontSize = if (compact) 9.sp else 11.sp,
                        fontFamily = tokens.fontFamily,
                    )
                }

                when (mode) {
                    PreviewScreenMode.HOME -> {
                        val cols = gridConfig.gridColumns.coerceIn(4, 5)
                        val icons = theme.iconPackConfig.icons.take(if (compact) 8 else 12)
                        val iconBoxSize = if (compact) 28.dp else (gridConfig.iconSizeDp.coerceIn(40, 52)).dp
                        val radius = if (compact) (tokens.iconCornerRadius * 0.65f) else tokens.iconCornerRadius

                        LazyVerticalGrid(
                            columns = GridCells.Fixed(cols),
                            contentPadding = PaddingValues(vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp),
                            verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            items(icons) { iconSpec ->
                                PreviewIconTile(
                                    iconSpec = iconSpec,
                                    theme = theme,
                                    tokens = tokens,
                                    iconSize = iconBoxSize,
                                    cornerRadius = radius,
                                    showLabel = gridConfig.showAppLabels && !compact,
                                )
                            }
                        }

                        // Translucent Floating Dock matching LauncherHomeScreen tokens
                        Box(modifier = Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .clip(RoundedCornerShape(tokens.dockCornerRadius))
                                    .laminaBackdropBlur(tokens)
                                    .background(tokens.dockContainerColor),
                            )
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(tokens.dockCornerRadius),
                                color = Color.Transparent,
                                border = BorderStroke(1.dp, tokens.glassBorderColor),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(
                                            horizontal = if (compact) 8.dp else 14.dp,
                                            vertical = if (compact) 6.dp else 10.dp,
                                        ),
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                ) {
                                    icons.take(4).forEach { dockIcon ->
                                        PreviewIconTile(
                                            iconSpec = dockIcon,
                                            theme = theme,
                                            tokens = tokens,
                                            iconSize = if (compact) 24.dp else 38.dp,
                                            cornerRadius = if (compact) 7.dp else tokens.iconCornerRadius * 0.85f,
                                            showLabel = false,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    PreviewScreenMode.FOLDER -> {
                        val icons = theme.iconPackConfig.icons.take(9)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = "Productivity",
                                color = tokens.textOnWallpaper,
                                fontSize = (18f * tokens.typographyScale).sp,
                                fontWeight = tokens.displayFontWeight,
                                fontFamily = tokens.fontFamily,
                            )
                            Spacer(Modifier.height(12.dp))
                            Box(modifier = Modifier.fillMaxWidth()) {
                                Box(
                                    modifier = Modifier
                                        .matchParentSize()
                                        .clip(RoundedCornerShape(tokens.cardCornerRadius))
                                        .laminaBackdropBlur(tokens)
                                        .background(tokens.folderContainerColor),
                                )
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(tokens.cardCornerRadius),
                                    color = Color.Transparent,
                                    border = BorderStroke(1.dp, tokens.glassBorderColor),
                                ) {
                                    LazyVerticalGrid(
                                        columns = GridCells.Fixed(3),
                                        contentPadding = PaddingValues(14.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(14.dp),
                                        modifier = Modifier.height(260.dp),
                                    ) {
                                        items(icons) { iconSpec ->
                                            PreviewIconTile(
                                                iconSpec = iconSpec,
                                                theme = theme,
                                                tokens = tokens,
                                                iconSize = 44.dp,
                                                cornerRadius = tokens.iconCornerRadius,
                                                showLabel = gridConfig.showAppLabels,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    PreviewScreenMode.LOCK_SCREEN -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(top = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = null,
                                    tint = tokens.textOnWallpaper.copy(alpha = 0.9f),
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "Wednesday, Nov 25",
                                    color = tokens.textOnWallpaper.copy(alpha = 0.88f),
                                    fontSize = 14.sp,
                                    fontFamily = tokens.fontFamily,
                                )
                                Text(
                                    text = "9:41",
                                    color = tokens.textOnWallpaper,
                                    fontSize = (62f * tokens.typographyScale).sp,
                                    fontWeight = tokens.displayFontWeight,
                                    fontFamily = tokens.fontFamily,
                                )
                            }

                            Box(modifier = Modifier.fillMaxWidth()) {
                                Box(
                                    modifier = Modifier
                                        .matchParentSize()
                                        .clip(RoundedCornerShape(18.dp))
                                        .laminaBackdropBlur(tokens)
                                        .background(tokens.glassContainerColor),
                                )
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = Color.Transparent,
                                    border = BorderStroke(1.dp, tokens.glassBorderColor),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(
                                            text = theme.name,
                                            color = tokens.textPrimary,
                                            fontWeight = tokens.displayFontWeight,
                                            fontSize = 13.sp,
                                            fontFamily = tokens.fontFamily,
                                        )
                                        Text(
                                            text = "Simulated clock & glass preview. Android PIN/biometric security remains untouched.",
                                            color = tokens.textSecondary,
                                            fontSize = 11.sp,
                                            fontFamily = tokens.fontFamily,
                                        )
                                    }
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .width(92.dp)
                                    .height(4.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.7f)),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewIconTile(
    iconSpec: IconEntrySpec,
    theme: InstalledTheme,
    tokens: LaminaVisualTokens,
    iconSize: Dp,
    cornerRadius: Dp,
    showLabel: Boolean,
) {
    val context = LocalContext.current
    val iconFile = if (iconSpec.asset.isNotBlank() && theme.installRootPath.isNotBlank()) {
        File(theme.installRootPath, iconSpec.asset).takeIf { it.exists() }
    } else {
        null
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Surface(
            modifier = Modifier.size(iconSize),
            shape = RoundedCornerShape(cornerRadius),
            color = if (iconFile != null) tokens.iconAdaptiveBackground else tokens.accentColor.copy(alpha = 0.88f),
            border = BorderStroke(0.75.dp, tokens.glassBorderColor),
            shadowElevation = if (tokens.reducedEffectsActive) 0.dp else 2.dp,
        ) {
            if (iconFile != null) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(iconFile)
                        .decoderFactory(SvgDecoder.Factory())
                        .build(),
                    contentDescription = iconSpec.label,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(tokens.accentColor.copy(alpha = 0.85f)),
                ) {
                    Text(
                        text = iconSpec.label.take(1).uppercase(),
                        color = Color.White,
                        fontWeight = tokens.displayFontWeight,
                        fontFamily = tokens.fontFamily,
                        fontSize = (iconSize.value * 0.42f).sp,
                    )
                }
            }
        }
        if (showLabel) {
            Text(
                text = iconSpec.label,
                fontSize = (10f * tokens.typographyScale).sp,
                color = tokens.textOnWallpaper,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontFamily = tokens.fontFamily,
                fontWeight = tokens.bodyFontWeight,
            )
        }
    }
}
