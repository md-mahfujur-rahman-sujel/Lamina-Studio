package org.lamina.android.feature.launcher

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.decode.SvgDecoder
import coil.request.ImageRequest
import org.lamina.android.core.designsystem.LaminaVisualTokens
import org.lamina.android.core.designsystem.laminaBackdropBlur
import org.lamina.android.core.model.InstalledTheme
import org.lamina.android.core.model.LauncherAppInfo
import org.lamina.android.core.model.LauncherDrawerSortOrder
import org.lamina.android.core.model.LauncherSlotItem
import org.lamina.android.core.themeengine.ThemeAssetResolver

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppDrawerOverlay(
    state: LauncherUiState,
    currentPageIndex: Int,
    tokens: LaminaVisualTokens,
    loadIconBitmap: suspend (String, String) -> Bitmap?,
    onClose: () -> Unit,
    onQueryChange: (String) -> Unit,
    onSelectSort: (LauncherDrawerSortOrder) -> Unit,
    onToggleSystemApps: () -> Unit,
    onSelectCategory: (String) -> Unit,
    onLaunchApp: (LauncherAppInfo) -> Unit,
    onPinToPage: (LauncherAppInfo) -> Unit,
    onPinToDock: (LauncherAppInfo) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onOpenIconMapper: (String) -> Unit,
    onOpenAppInfo: (String) -> Unit,
) {
    val searchFocusRequester = remember { FocusRequester() }
    val sortOrder = state.gridConfig.resolveSortOrder()
    val favoritesSet = remember(state.workspace.favoriteComponentKeys) {
        state.workspace.favoriteComponentKeys.toSet()
    }

    LaunchedEffect(state.focusDrawerSearch) {
        if (state.focusDrawerSearch) {
            runCatching { searchFocusRequester.requestFocus() }
        }
    }

    val drawerScrimColor = if (tokens.isDark) {
        Color(0xD80A101D)
    } else {
        Color(0xDE111827)
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .background(drawerScrimColor)
            .statusBarsPadding()
            .navigationBarsPadding(),
        color = Color.Transparent,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "App Library (${state.drawerApps.size})",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    fontFamily = tokens.fontFamily,
                    fontWeight = tokens.displayFontWeight,
                )
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close app drawer", tint = Color.White)
                }
            }

            OutlinedTextField(
                value = state.drawerSearchQuery,
                onValueChange = onQueryChange,
                placeholder = { Text("Search installed apps or package IDs") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (state.drawerSearchQuery.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(searchFocusRequester),
            )

            Spacer(Modifier.height(10.dp))

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(LauncherDrawerSortOrder.entries) { order ->
                    FilterChip(
                        selected = sortOrder == order,
                        onClick = { onSelectSort(order) },
                        label = { Text(order.label) },
                    )
                }
                item {
                    FilterChip(
                        selected = state.includeSystemAppsInDrawer,
                        onClick = onToggleSystemApps,
                        label = { Text(if (state.includeSystemAppsInDrawer) "All + System" else "User Apps Only") },
                    )
                }
            }

            if (sortOrder == LauncherDrawerSortOrder.CATEGORY && state.drawerCategories.size > 1) {
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(state.drawerCategories) { cat ->
                        FilterChip(
                            selected = state.selectedDrawerCategory == cat,
                            onClick = { onSelectCategory(cat) },
                            label = { Text(cat) },
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            if (state.drawerApps.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "No matching launchable apps found.",
                        color = Color.White.copy(alpha = 0.72f),
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = tokens.fontFamily,
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(
                        AdaptiveLauncherLayout.gridColumns(
                            LocalConfiguration.current.screenWidthDp,
                            state.gridConfig.gridColumns,
                        ),
                    ),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    items(state.drawerApps, key = { it.componentKey }) { app ->
                        var menuExpanded by remember { mutableStateOf(false) }
                        val isFav = app.componentKey in favoritesSet

                        Box(contentAlignment = Alignment.TopCenter) {
                            LauncherAppTile(
                                packageName = app.packageName,
                                activityName = app.activityName,
                                label = app.label,
                                mappedThemeAsset = state.workspace.iconMappings[app.componentKey],
                                activeTheme = state.activeTheme,
                                tokens = tokens,
                                adaptiveBackgroundEnabled = state.themeAppState.adaptiveIconBackgroundEnabled,
                                isAvailable = app.isAvailable && app.isEnabled,
                                iconSize = state.gridConfig.iconSizeDp.dp,
                                showLabel = true,
                                loadIconBitmap = loadIconBitmap,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .combinedClickable(
                                        onClick = { onLaunchApp(app) },
                                        onLongClick = { menuExpanded = true },
                                    ),
                            )

                            if (isFav) {
                                Icon(
                                    imageVector = Icons.Rounded.Star,
                                    contentDescription = "Favorite",
                                    tint = Color(0xFFFACC15),
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(end = 6.dp)
                                        .size(14.dp),
                                )
                            }

                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Launch ${app.label}") },
                                    onClick = {
                                        menuExpanded = false
                                        onLaunchApp(app)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Add to Home Page ${currentPageIndex + 1}") },
                                    onClick = {
                                        menuExpanded = false
                                        onPinToPage(app)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Pin to Dock") },
                                    onClick = {
                                        menuExpanded = false
                                        onPinToDock(app)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(if (isFav) "Remove Favorite" else "Add to Favorites") },
                                    leadingIcon = {
                                        Icon(
                                            if (isFav) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                            contentDescription = null,
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onToggleFavorite(app.componentKey)
                                    },
                                )
                                if ((state.activeTheme?.iconPackConfig?.icons?.size ?: 0) > 0) {
                                    DropdownMenuItem(
                                        text = { Text("Map Custom Theme Icon") },
                                        onClick = {
                                            menuExpanded = false
                                            onOpenIconMapper(app.componentKey)
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("App Info") },
                                    onClick = {
                                        menuExpanded = false
                                        onOpenAppInfo(app.packageName)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FolderModalOverlay(
    folder: LauncherSlotItem.Folder,
    allApps: List<LauncherAppInfo>,
    availableKeys: Set<String>,
    iconMappings: Map<String, String>,
    activeTheme: InstalledTheme?,
    tokens: LaminaVisualTokens,
    adaptiveBackgroundEnabled: Boolean = true,
    loadIconBitmap: suspend (String, String) -> Bitmap?,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit,
    onLaunchApp: (LauncherSlotItem.AppShortcut) -> Unit,
    onRemoveAppFromFolder: (appItemId: String, moveOutToPage: Boolean) -> Unit,
    onAddAppToFolder: (LauncherAppInfo) -> Unit,
    onOpenAppInfo: (String) -> Unit,
) {
    var titleDraft by remember(folder.itemId, folder.title) { mutableStateOf(folder.title) }
    var showAddAppPicker by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x99020617))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        ) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(tokens.cardCornerRadius))
                    .laminaBackdropBlur(tokens)
                    .background(if (tokens.isDark) tokens.folderContainerColor else Color(0xEC1E293B)),
            )
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(tokens.cardCornerRadius),
                color = Color.Transparent,
                border = BorderStroke(1.dp, tokens.glassBorderColor),
                shadowElevation = if (tokens.reducedEffectsActive) 0.dp else 14.dp,
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = titleDraft,
                            onValueChange = {
                                titleDraft = it
                                onRename(it)
                            },
                            singleLine = true,
                            label = { Text("Folder Name") },
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { showAddAppPicker = true }) {
                            Icon(Icons.Rounded.Add, contentDescription = "Add app to folder", tint = Color.White)
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close folder", tint = Color.White)
                        }
                    }

                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.heightIn(min = 140.dp, max = 340.dp),
                    ) {
                        items(folder.apps, key = { it.itemId }) { shortcut ->
                            var itemMenu by remember { mutableStateOf(false) }
                            Box(contentAlignment = Alignment.TopCenter) {
                                LauncherAppTile(
                                    packageName = shortcut.packageName,
                                    activityName = shortcut.activityName,
                                    label = shortcut.cachedLabel,
                                    mappedThemeAsset = iconMappings[shortcut.componentKey],
                                    activeTheme = activeTheme,
                                    tokens = tokens,
                                    adaptiveBackgroundEnabled = adaptiveBackgroundEnabled,
                                    isAvailable = shortcut.componentKey in availableKeys,
                                    iconSize = 54.dp,
                                    showLabel = true,
                                    loadIconBitmap = loadIconBitmap,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .combinedClickable(
                                            onClick = { onLaunchApp(shortcut) },
                                            onLongClick = { itemMenu = true },
                                        ),
                                )

                                DropdownMenu(
                                    expanded = itemMenu,
                                    onDismissRequest = { itemMenu = false },
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Launch") },
                                        onClick = {
                                            itemMenu = false
                                            onLaunchApp(shortcut)
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Move Out to Home Page") },
                                        onClick = {
                                            itemMenu = false
                                            onRemoveAppFromFolder(shortcut.itemId, true)
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Remove from Folder") },
                                        leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
                                        onClick = {
                                            itemMenu = false
                                            onRemoveAppFromFolder(shortcut.itemId, false)
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("App Info") },
                                        onClick = {
                                            itemMenu = false
                                            onOpenAppInfo(shortcut.packageName)
                                        },
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        text = "Tap an app to launch · Long-press inside folder to move out or remove",
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 11.sp,
                        fontFamily = tokens.fontFamily,
                    )
                }
            }
        }
    }

    if (showAddAppPicker) {
        val existingKeys = folder.apps.map { it.componentKey }.toSet()
        val candidates = allApps.filter { it.componentKey !in existingKeys }
        AlertDialog(
            onDismissRequest = { showAddAppPicker = false },
            title = { Text("Add App to ${folder.title}") },
            text = {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(candidates, key = { it.componentKey }) { app ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clickable {
                                    onAddAppToFolder(app)
                                    showAddAppPicker = false
                                }
                                .padding(4.dp),
                        ) {
                            LauncherAppIconGraphic(
                                packageName = app.packageName,
                                activityName = app.activityName,
                                label = app.label,
                                mappedThemeAsset = iconMappings[app.componentKey],
                                activeTheme = activeTheme,
                                tokens = tokens,
                                adaptiveBackgroundEnabled = adaptiveBackgroundEnabled,
                                isAvailable = app.isAvailable,
                                iconSize = 44.dp,
                                loadIconBitmap = loadIconBitmap,
                            )
                            Text(
                                text = app.label,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAddAppPicker = false }) {
                    Text("Close")
                }
            },
        )
    }
}

@Composable
fun CustomIconMapperDialog(
    componentKey: String,
    activeTheme: InstalledTheme?,
    onSelectAsset: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val icons = activeTheme?.iconPackConfig?.icons.orEmpty()
    val installRoot = activeTheme?.installRootPath.orEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Custom Icon Mapping") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Target: $componentKey",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (icons.isEmpty() || installRoot.isBlank()) {
                    Text(
                        text = "The active profile does not include extracted icon assets. Import a Standard Theme Package .zip from Lamina Studio to map custom icons.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier.heightIn(max = 280.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(icons, key = { it.id }) { iconSpec ->
                            val iconFile = activeTheme?.let {
                                ThemeAssetResolver.resolveIconAssetFile(it, iconSpec.asset)
                            }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .clickable { onSelectAsset(iconSpec.asset) }
                                    .padding(4.dp),
                            ) {
                                Surface(
                                    modifier = Modifier.size(44.dp),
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
                                            Text(iconSpec.label.take(1))
                                        }
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(iconSpec.label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { onSelectAsset(null) }) {
                Text("Use Original Android Icon")
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
    )
}
