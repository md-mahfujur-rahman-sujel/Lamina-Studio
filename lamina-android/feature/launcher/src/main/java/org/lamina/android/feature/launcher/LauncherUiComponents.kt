package org.lamina.android.feature.launcher

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.decode.SvgDecoder
import coil.request.ImageRequest
import org.lamina.android.core.designsystem.AmberWarning
import org.lamina.android.core.designsystem.LaminaTokenEngine
import org.lamina.android.core.designsystem.LaminaVisualTokens
import org.lamina.android.core.designsystem.laminaBackdropBlur
import org.lamina.android.core.model.InstalledTheme
import org.lamina.android.core.model.LauncherSlotItem
import org.lamina.android.core.themeengine.ThemeAssetResolver

@Composable
fun rememberThemeFontFamily(theme: InstalledTheme?): FontFamily {
    return remember(theme?.bundledFontPath, theme?.fontRenderableOnAndroid, theme?.typographyConfig?.fontFamily) {
        LaminaTokenEngine.resolveTypographyToken(theme).fontFamily
    }
}

@Composable
fun LauncherAppIconGraphic(
    packageName: String,
    activityName: String,
    label: String,
    mappedThemeAsset: String?,
    activeTheme: InstalledTheme?,
    tokens: LaminaVisualTokens,
    adaptiveBackgroundEnabled: Boolean = true,
    isAvailable: Boolean,
    iconSize: Dp,
    loadIconBitmap: suspend (String, String) -> Bitmap?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val maskShape = activeTheme?.iconPackConfig?.maskShape ?: activeTheme?.launcherConfig?.maskShape ?: "squircle"
    val curvature = activeTheme?.launcherConfig?.squircleCurvature ?: activeTheme?.iconPackConfig?.squircleCurvature ?: 24
    val cornerDp = LaminaTokenEngine.computeIconCornerRadius(iconSize.value.toInt(), maskShape, curvature)

    val customIconFile = remember(mappedThemeAsset, activeTheme?.installRootPath) {
        if (activeTheme != null && !mappedThemeAsset.isNullOrBlank()) {
            ThemeAssetResolver.resolveIconAssetFile(activeTheme, mappedThemeAsset)
        } else {
            null
        }
    }

    val realBitmap by produceState<Bitmap?>(initialValue = null, packageName, activityName, customIconFile) {
        value = if (customIconFile == null) loadIconBitmap(packageName, activityName) else null
    }

    val containerBg = when {
        customIconFile != null -> if (adaptiveBackgroundEnabled) tokens.iconAdaptiveBackground else Color.Transparent
        realBitmap != null -> if (adaptiveBackgroundEnabled) tokens.iconAdaptiveBackground.copy(alpha = 0.35f) else Color.Transparent
        else -> tokens.accentColor.copy(alpha = 0.88f)
    }

    Box(
        modifier = modifier
            .size(iconSize)
            .alpha(if (isAvailable) 1f else 0.50f),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(cornerDp),
            color = containerBg,
            border = BorderStroke(0.75.dp, tokens.glassBorderColor),
            shadowElevation = if (tokens.reducedEffectsActive) 0.dp else 2.dp,
        ) {
            when {
                customIconFile != null -> {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(customIconFile)
                            .decoderFactory(SvgDecoder.Factory())
                            .build(),
                        contentDescription = label,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                realBitmap != null -> {
                    Image(
                        bitmap = realBitmap!!.asImageBitmap(),
                        contentDescription = label,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                else -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(tokens.accentColor.copy(alpha = 0.88f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label.take(1).uppercase(),
                            color = Color.White,
                            fontWeight = tokens.displayFontWeight,
                            fontFamily = tokens.fontFamily,
                            fontSize = (iconSize.value * 0.42f).sp,
                        )
                    }
                }
            }
        }

        if (!isAvailable) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(AmberWarning),
                contentAlignment = Alignment.Center,
            ) {
                Text("!", color = Color.Black, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun LauncherAppTile(
    packageName: String,
    activityName: String,
    label: String,
    mappedThemeAsset: String?,
    activeTheme: InstalledTheme?,
    tokens: LaminaVisualTokens,
    adaptiveBackgroundEnabled: Boolean = true,
    isAvailable: Boolean,
    iconSize: Dp,
    showLabel: Boolean,
    isDropTargetHighlighted: Boolean = false,
    loadIconBitmap: suspend (String, String) -> Bitmap?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .then(
                if (isDropTargetHighlighted) {
                    Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(tokens.accentColor.copy(alpha = 0.28f))
                        .padding(4.dp)
                } else {
                    Modifier.padding(2.dp)
                },
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        LauncherAppIconGraphic(
            packageName = packageName,
            activityName = activityName,
            label = label,
            mappedThemeAsset = mappedThemeAsset,
            activeTheme = activeTheme,
            tokens = tokens,
            adaptiveBackgroundEnabled = adaptiveBackgroundEnabled,
            isAvailable = isAvailable,
            iconSize = iconSize,
            loadIconBitmap = loadIconBitmap,
        )
        if (showLabel) {
            Text(
                text = label,
                color = tokens.textOnWallpaper,
                fontSize = (11f * tokens.typographyScale).sp,
                fontFamily = tokens.fontFamily,
                fontWeight = tokens.bodyFontWeight,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
fun LauncherFolderTile(
    folder: LauncherSlotItem.Folder,
    activeTheme: InstalledTheme?,
    tokens: LaminaVisualTokens,
    adaptiveBackgroundEnabled: Boolean = true,
    iconMappings: Map<String, String>,
    availableKeys: Set<String>,
    iconSize: Dp,
    showLabel: Boolean,
    isDropTargetHighlighted: Boolean = false,
    loadIconBitmap: suspend (String, String) -> Bitmap?,
    modifier: Modifier = Modifier,
) {
    val miniSize = (iconSize.value * 0.36f).dp
    val previews = folder.apps.take(4)
    val folderCorner = (iconSize.value * 0.28f).dp

    Column(
        modifier = modifier
            .then(
                if (isDropTargetHighlighted) {
                    Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(tokens.accentColor.copy(alpha = 0.30f))
                        .padding(4.dp)
                } else {
                    Modifier.padding(2.dp)
                },
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(modifier = Modifier.size(iconSize)) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(folderCorner))
                    .laminaBackdropBlur(tokens)
                    .background(tokens.folderContainerColor),
            )
            Surface(
                modifier = Modifier.fillMaxSize(),
                shape = RoundedCornerShape(folderCorner),
                color = Color.Transparent,
                border = BorderStroke(
                    width = if (isDropTargetHighlighted) 2.dp else 1.dp,
                    color = if (isDropTargetHighlighted) tokens.accentColor else tokens.glassBorderColor,
                ),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(5.dp),
                    verticalArrangement = Arrangement.SpaceEvenly,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    for (rowIdx in 0..1) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            for (colIdx in 0..1) {
                                val item = previews.getOrNull(rowIdx * 2 + colIdx)
                                if (item != null) {
                                    LauncherAppIconGraphic(
                                        packageName = item.packageName,
                                        activityName = item.activityName,
                                        label = item.cachedLabel,
                                        mappedThemeAsset = iconMappings[item.componentKey],
                                        activeTheme = activeTheme,
                                        tokens = tokens,
                                        adaptiveBackgroundEnabled = adaptiveBackgroundEnabled,
                                        isAvailable = item.componentKey in availableKeys,
                                        iconSize = miniSize,
                                        loadIconBitmap = loadIconBitmap,
                                    )
                                } else {
                                    Box(modifier = Modifier.size(miniSize))
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showLabel) {
            Text(
                text = folder.title,
                color = tokens.textOnWallpaper,
                fontSize = (11f * tokens.typographyScale).sp,
                fontFamily = tokens.fontFamily,
                fontWeight = tokens.bodyFontWeight,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}
