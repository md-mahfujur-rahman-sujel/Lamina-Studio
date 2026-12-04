package org.lamina.android.feature.launcher

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.decode.SvgDecoder
import coil.request.ImageRequest
import kotlinx.coroutines.launch
import org.lamina.android.core.designsystem.AmberWarning
import org.lamina.android.core.designsystem.LaminaMotionEngine
import org.lamina.android.core.designsystem.LaminaVisualTokens
import org.lamina.android.core.designsystem.laminaBackdropBlur
import org.lamina.android.core.designsystem.laminaPressScale
import org.lamina.android.core.designsystem.rememberLaminaMotionProfile
import org.lamina.android.core.designsystem.rememberLaminaVisualTokens
import org.lamina.android.core.model.InstalledTheme
import org.lamina.android.core.model.LauncherSlotItem
import org.lamina.android.core.model.LauncherWallpaperSource
import org.lamina.android.core.themeengine.ThemeAssetResolver
import org.lamina.android.core.widgetengine.LaminaAndroidWidgetCard
import org.lamina.android.core.widgetengine.WidgetLayoutEngine
import org.lamina.android.core.widgetengine.WidgetPickerSheet
import org.lamina.android.core.widgetengine.WidgetProviderDescriptor
import kotlin.math.abs
import kotlin.math.roundToInt

private data class ActiveDragSession(
    val sourcePageIndex: Int?,
    val sourceDockIndex: Int?,
    val item: LauncherSlotItem,
    val pointerRootPos: Offset,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LauncherHomeScreen(
    viewModel: LauncherViewModel,
    foldPosture: LaminaFoldPosture = LaminaFoldPosture.FLAT,
    onRequestSetDefaultLauncher: () -> Unit,
    onOpenSystemHomeSettings: () -> Unit,
    onOpenLaminaStudio: () -> Unit,
    onRequestWidgetBind: (Int, WidgetProviderDescriptor) -> Unit = { _, _ -> },
    onLaunchWidgetConfigure: (Int, WidgetProviderDescriptor) -> Unit = { _, _ -> },
    onOpenControlCenter: () -> Unit = {},
    onOpenNotificationsCompanion: () -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val pages = state.workspace.pages.ifEmpty { listOf(org.lamina.android.core.model.LauncherPageSpec("page-0")) }
    val pagerState = rememberPagerState(pageCount = { pages.size.coerceAtLeast(1) })
    val scope = rememberCoroutineScope()
    val config = LocalConfiguration.current
    val currentWindowWidthDp = config.screenWidthDp
    val adaptiveSpec = AdaptiveLauncherLayout.resolveAdaptiveSpec(
        widthDp = config.screenWidthDp,
        heightDp = config.screenHeightDp,
        requestedColumns = state.gridConfig.gridColumns,
        requestedDockMax = state.gridConfig.dockSlotCount,
        launcherConfig = state.activeTheme?.launcherConfig,
        posture = foldPosture,
    )
    val adaptiveGridColumns = adaptiveSpec.gridColumns
    val availableKeys = remember(state.apps) {
        state.apps.filter { it.isAvailable && it.isEnabled }.map { it.componentKey }.toSet()
    }

    val tokens = rememberLaminaVisualTokens(
        theme = state.activeTheme,
        gridConfig = state.gridConfig,
        darkModeOverride = state.appSettings.darkModeOverride,
        userAccentOverrideHex = state.themeAppState.userAccentOverrideHex,
        useDynamicSystemAccent = state.themeAppState.useDynamicSystemAccent,
        reducedEffectsMode = state.themeAppState.reducedEffectsMode || state.appSettings.reducedTransparency,
        adaptiveIconBackgroundHex = state.themeAppState.adaptiveIconBackgroundHex,
    )

    val motionProfile = rememberLaminaMotionProfile(
        animationConfig = state.activeTheme?.animationConfig,
        userPresetOverride = state.gridConfig.motionPreset,
        reducedMotionAccessibility = state.appSettings.reducedMotion,
    )

    LaunchedEffect(Unit) {
        viewModel.hostEvents.collect { event ->
            when (event) {
                LauncherHostEvent.JumpToFirstPage -> pagerState.animateScrollToPage(0)
                LauncherHostEvent.OpenLaminaStudio -> onOpenLaminaStudio()
                LauncherHostEvent.SwitchDefaultLauncher -> onOpenSystemHomeSettings()
                LauncherHostEvent.OpenControlCenter -> onOpenControlCenter()
                LauncherHostEvent.OpenNotificationsCompanion -> onOpenNotificationsCompanion()
                is LauncherHostEvent.RequestWidgetBind -> onRequestWidgetBind(event.appWidgetId, event.descriptor)
                is LauncherHostEvent.LaunchWidgetConfigure -> onLaunchWidgetConfigure(event.appWidgetId, event.descriptor)
            }
        }
    }

    BackHandler(
        enabled = state.drawerOpen ||
            state.openFolderLocation != null ||
            state.settingsSheetOpen ||
            state.widgetPickerOpen ||
            state.widgetResizeTarget != null ||
            state.editMode ||
            state.iconMappingTargetKey != null ||
            pagerState.currentPage > 0,
    ) {
        if (!viewModel.handleHomeButtonOrBackPress() && pagerState.currentPage > 0) {
            scope.launch { pagerState.animateScrollToPage(0) }
        }
    }

    var rootTopLeft by remember { mutableStateOf(Offset.Zero) }
    var rootSizePx by remember { mutableStateOf(IntSize.Zero) }
    val pageSlotBounds = remember { mutableStateMapOf<String, Rect>() }
    val dockSlotBounds = remember { mutableStateMapOf<Int, Rect>() }
    var dockAreaBounds by remember { mutableStateOf<Rect?>(null) }
    var dragSession by remember { mutableStateOf<ActiveDragSession?>(null) }
    // Pointer position lives in its own state and is only read in layout/derived scopes,
    // so moving a finger never recomposes the whole home screen.
    var dragPointerRoot by remember { mutableStateOf(Offset.Zero) }

    // derivedStateOf: readers only recompose when the hovered target actually changes.
    val hoveredPageTarget: Pair<Int, String>? by remember {
        derivedStateOf<Pair<Int, String>?> {
            val session = dragSession ?: return@derivedStateOf null
            val pointer = dragPointerRoot
            val curPage = pagerState.currentPage
            var hit: Pair<Int, String>? = null
            for ((key, rect) in pageSlotBounds) {
                val parts = key.split(":", limit = 3)
                val pIdx = parts.getOrNull(1)?.toIntOrNull()
                val itemId = parts.getOrNull(2)
                if (pIdx == curPage && itemId != null && itemId != session.item.itemId && rect.contains(pointer)) {
                    hit = pIdx to itemId
                    break
                }
            }
            hit
        }
    }

    val hoveredDockIndex: Int? by remember {
        derivedStateOf<Int?> {
            val session = dragSession ?: return@derivedStateOf null
            if (session.item !is LauncherSlotItem.AppShortcut) return@derivedStateOf null
            val pointer = dragPointerRoot
            val slotHit = dockSlotBounds.entries.firstOrNull { it.value.contains(pointer) }?.key
            if (slotHit != null) return@derivedStateOf slotHit
            if (dockAreaBounds?.contains(pointer) == true) {
                state.workspace.dockItems.size
            } else {
                null
            }
        }
    }

    fun finishDrag() {
        val session = dragSession ?: return
        // Read hover results before clearing the session (they are derived from it).
        val targetDock = hoveredDockIndex
        val targetSlot = hoveredPageTarget
        val dropPointer = dragPointerRoot
        dragSession = null

        when {
            targetDock != null && session.item is LauncherSlotItem.AppShortcut -> {
                if (session.sourceDockIndex != null) {
                    viewModel.reorderDockItem(session.item.itemId, targetDock)
                } else if (session.sourcePageIndex != null) {
                    viewModel.movePageAppToDock(session.sourcePageIndex, session.item.itemId, targetDock)
                }
            }
            targetSlot != null -> {
                val (targetPageIdx, targetItemId) = targetSlot
                val targetRect = pageSlotBounds["page:$targetPageIdx:$targetItemId"]
                val dropCenterMerge = if (targetRect != null && session.item is LauncherSlotItem.AppShortcut) {
                    val inner = targetRect.deflate(targetRect.width * 0.22f)
                    inner.contains(dropPointer)
                } else {
                    false
                }

                if (dropCenterMerge && session.item is LauncherSlotItem.AppShortcut) {
                    viewModel.dropShortcutOntoItem(
                        sourcePageIndex = session.sourcePageIndex,
                        sourceDockItemId = if (session.sourceDockIndex != null) session.item.itemId else null,
                        draggedItemId = session.item.itemId,
                        targetPageIndex = targetPageIdx,
                        targetItemId = targetItemId,
                    )
                } else {
                    val destItems = pages.getOrNull(targetPageIdx)?.items.orEmpty()
                    val destIdx = destItems.indexOfFirst { it.itemId == targetItemId }.takeIf { it >= 0 }
                    if (session.sourceDockIndex != null) {
                        viewModel.moveDockItemToPage(session.item.itemId, targetPageIdx, destIdx)
                    } else if (session.sourcePageIndex != null) {
                        viewModel.movePageItem(session.sourcePageIndex, session.item.itemId, targetPageIdx, destIdx)
                    }
                }
            }
            session.sourceDockIndex != null && dockAreaBounds?.contains(dropPointer) == false -> {
                viewModel.moveDockItemToPage(session.item.itemId, pagerState.currentPage, null)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned {
                rootTopLeft = it.positionInRoot()
                rootSizePx = it.size
            },
    ) {
        // 1. Wallpaper layer (Theme wallpaper/gradient or transparent system wallpaper pass-through)
        LauncherWallpaperBackdrop(
            theme = state.activeTheme,
            tokens = tokens,
            wallpaperSource = state.gridConfig.resolveWallpaperSource(),
        )

        // 2. Main Interactive Home Surface
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .pointerInput(state.gesturePrefs) {
                    var cumulativeY = 0f
                    detectVerticalDragGestures(
                        onDragStart = { cumulativeY = 0f },
                        onVerticalDrag = { _, dragAmount -> cumulativeY += dragAmount },
                        onDragEnd = {
                            if (cumulativeY < -84f) {
                                viewModel.triggerGesture(LauncherGestureTrigger.SWIPE_UP)
                            } else if (cumulativeY > 84f) {
                                viewModel.triggerGesture(LauncherGestureTrigger.SWIPE_DOWN)
                            }
                        },
                    )
                }
                .pointerInput(state.gesturePrefs) {
                    detectTapGestures(
                        onDoubleTap = { viewModel.triggerGesture(LauncherGestureTrigger.DOUBLE_TAP) },
                        onLongPress = { viewModel.triggerGesture(LauncherGestureTrigger.LONG_PRESS_EMPTY) },
                    )
                },
        ) {
            // Top Utility & Theme Pill Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = tokens.glassContainerColor.copy(alpha = (tokens.glassOpacity * 0.55f).coerceIn(0.24f, 0.72f)),
                    border = BorderStroke(0.75.dp, tokens.glassBorderColor),
                    modifier = Modifier.clickable { viewModel.openSettingsSheet() },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Tune,
                            contentDescription = "Launcher settings",
                            tint = tokens.accentColor,
                            modifier = Modifier.size(16.dp),
                        )
                        val activeLabel = state.activeTheme?.name ?: "Lamina Default"
                        Text(
                            text = if (state.homeRoleStatus.isDefaultHome) {
                                "$activeLabel · Home"
                            } else {
                                "$activeLabel · Preview"
                            },
                            color = tokens.textPrimary,
                            fontSize = 11.sp,
                            fontWeight = tokens.displayFontWeight,
                            fontFamily = tokens.fontFamily,
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (state.editMode) {
                        FilledTonalButton(
                            onClick = { viewModel.openWidgetPicker(pagerState.currentPage, currentWindowWidthDp) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Icon(Icons.Rounded.Widgets, contentDescription = "Add widget", modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Widget", fontSize = 11.sp, fontFamily = tokens.fontFamily)
                        }
                        FilledTonalButton(
                            onClick = { viewModel.addPage() },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Add page", modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Page", fontSize = 11.sp, fontFamily = tokens.fontFamily)
                        }
                        if (pages.size > 1 && (pages.getOrNull(pagerState.currentPage)?.items?.isEmpty() == true)) {
                            FilledTonalButton(
                                onClick = { viewModel.removeEmptyPage(pagerState.currentPage) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            ) {
                                Text("- Page", fontSize = 11.sp, fontFamily = tokens.fontFamily)
                            }
                        }
                        FilledTonalButton(
                            onClick = { viewModel.setEditMode(false) },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        ) {
                            Text("Done", fontSize = 11.sp, fontFamily = tokens.fontFamily)
                        }
                    } else {
                        IconButton(
                            onClick = { viewModel.openWidgetPicker(pagerState.currentPage, currentWindowWidthDp) },
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Widgets,
                                contentDescription = "Add Android Widget",
                                tint = tokens.textOnWallpaper,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        IconButton(onClick = onOpenControlCenter, modifier = Modifier.size(34.dp)) {
                            Icon(
                                Icons.Rounded.Tune,
                                contentDescription = "Control Center Companion",
                                tint = tokens.textOnWallpaper,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        IconButton(onClick = { viewModel.openSettingsSheet() }, modifier = Modifier.size(34.dp)) {
                            Icon(
                                Icons.Rounded.Settings,
                                contentDescription = "Launcher settings",
                                tint = tokens.textOnWallpaper,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            // Status / Unavailable App Banner
            state.statusBanner?.let { banner ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xDD1E293B),
                    border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.45f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = banner,
                            color = Color.White,
                            fontSize = 12.sp,
                            fontFamily = tokens.fontFamily,
                            modifier = Modifier.weight(1f),
                        )
                        if (banner.contains("installed", ignoreCase = true) ||
                            banner.contains("disabled", ignoreCase = true) ||
                            banner.contains("found", ignoreCase = true)
                        ) {
                            TextButton(onClick = { viewModel.pruneUnavailableItems() }) {
                                Text("Clean", color = AmberWarning, fontSize = 12.sp)
                            }
                        }
                        IconButton(onClick = { viewModel.dismissBanner() }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Dismiss", tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // 3. Home Pages Grid (GPU graphicsLayer Motion Physics + Real AppWidgetHost)
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = dragSession == null,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) { pageIndex ->
                val page = pages.getOrNull(pageIndex)
                val items = page?.items.orEmpty()
                val pageCols = adaptiveGridColumns

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            if (!motionProfile.reducedMotion) {
                                // Read the pager offset here (layer phase) so scrolling never recomposes the page grid.
                                val pageAbsOffset = abs(
                                    ((pagerState.currentPage - pageIndex) + pagerState.currentPageOffsetFraction)
                                        .coerceIn(-1f, 1f),
                                )
                                val depthScale = 1f - (pageAbsOffset * motionProfile.scaleIntensity.coerceIn(0f, 0.14f))
                                scaleX = depthScale
                                scaleY = depthScale
                                alpha = if (motionProfile.opacityTransition) {
                                    (1f - pageAbsOffset * 0.25f).coerceIn(0.65f, 1f)
                                } else {
                                    1f
                                }
                            }
                        },
                ) {
                    if (items.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(tokens.cardCornerRadius),
                                color = tokens.glassContainerColor,
                                border = BorderStroke(1.dp, tokens.glassBorderColor),
                            ) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        "Page ${pageIndex + 1} is empty",
                                        color = tokens.textPrimary,
                                        fontWeight = tokens.displayFontWeight,
                                        fontFamily = tokens.fontFamily,
                                    )
                                    Text(
                                        text = "Swipe up for App Library or add real Android widgets here.",
                                        color = tokens.textSecondary,
                                        fontSize = 12.sp,
                                        fontFamily = tokens.fontFamily,
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilledTonalButton(onClick = { viewModel.openDrawer(focusSearch = false) }) {
                                            Text("App Library", fontFamily = tokens.fontFamily)
                                        }
                                        FilledTonalButton(onClick = { viewModel.openWidgetPicker(pageIndex, currentWindowWidthDp) }) {
                                            Text("Add Widget", fontFamily = tokens.fontFamily)
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(pageCols),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            itemsIndexed(
                                items = items,
                                key = { _, it -> it.itemId },
                                span = { _, item ->
                                    GridItemSpan(
                                        when (item) {
                                            is LauncherSlotItem.WidgetItem -> item.colSpan.coerceIn(1, pageCols)
                                            else -> 1
                                        },
                                    )
                                },
                            ) { itemIdx, item ->
                                var menuExpanded by remember { mutableStateOf(false) }
                                val isDraggingThis = dragSession?.item?.itemId == item.itemId
                                val isHighlighted = hoveredPageTarget?.let { it.first == pageIndex && it.second == item.itemId } ?: false
                                val pressSource = remember { MutableInteractionSource() }
                                val itemHaptics = LocalHapticFeedback.current
                                val isPressed by pressSource.collectIsPressedAsState()

                                Box(
                                    modifier = Modifier
                                        .animateItem()
                                        .alpha(if (isDraggingThis) 0.25f else 1f)
                                        .laminaPressScale(isPressed && !state.editMode && !isDraggingThis, motionProfile)
                                        .onGloballyPositioned { coords ->
                                            pageSlotBounds["page:$pageIndex:${item.itemId}"] = coords.boundsInRoot()
                                        }
                                        .then(
                                            if (state.editMode) {
                                                Modifier.pointerInput(item.itemId, pageIndex) {
                                                    detectDragGestures(
                                                        onDragStart = { localOffset ->
                                                            val bounds = pageSlotBounds["page:$pageIndex:${item.itemId}"]
                                                            val rootPos = (bounds?.topLeft ?: Offset.Zero) + localOffset
                                                            dragPointerRoot = rootPos
                                                            dragSession = ActiveDragSession(
                                                                sourcePageIndex = pageIndex,
                                                                sourceDockIndex = null,
                                                                item = item,
                                                                pointerRootPos = rootPos,
                                                            )
                                                        },
                                                        onDrag = { change, dragAmount ->
                                                            change.consume()
                                                            dragPointerRoot += dragAmount
                                                        },
                                                        onDragEnd = { finishDrag() },
                                                        onDragCancel = { dragSession = null },
                                                    )
                                                }
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .combinedClickable(
                                            interactionSource = pressSource,
                                            indication = null,
                                            onClick = {
                                                if (!state.editMode) {
                                                    when (item) {
                                                        is LauncherSlotItem.AppShortcut ->
                                                            viewModel.launchApp(item.packageName, item.activityName, item.cachedLabel)
                                                        is LauncherSlotItem.Folder ->
                                                            viewModel.openFolder(pageIndex, item.itemId)
                                                        is LauncherSlotItem.WidgetItem -> Unit
                                                    }
                                                } else {
                                                    when (item) {
                                                        is LauncherSlotItem.Folder -> viewModel.openFolder(pageIndex, item.itemId)
                                                        is LauncherSlotItem.WidgetItem -> viewModel.openWidgetResize(pageIndex, item.itemId)
                                                        is LauncherSlotItem.AppShortcut -> Unit
                                                    }
                                                }
                                            },
                                            onLongClick = {
                                                itemHaptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                menuExpanded = true
                                            },
                                        ),
                                    contentAlignment = Alignment.TopCenter,
                                ) {
                                    when (item) {
                                        is LauncherSlotItem.AppShortcut -> {
                                            LauncherAppTile(
                                                packageName = item.packageName,
                                                activityName = item.activityName,
                                                label = item.cachedLabel,
                                                mappedThemeAsset = state.workspace.iconMappings[item.componentKey],
                                                activeTheme = state.activeTheme,
                                                tokens = tokens,
                                                adaptiveBackgroundEnabled = state.themeAppState.adaptiveIconBackgroundEnabled,
                                                isAvailable = item.componentKey in availableKeys,
                                                iconSize = state.gridConfig.iconSizeDp.dp,
                                                showLabel = state.gridConfig.showAppLabels,
                                                isDropTargetHighlighted = isHighlighted,
                                                loadIconBitmap = viewModel::loadIconBitmap,
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                        }
                                        is LauncherSlotItem.Folder -> {
                                            LauncherFolderTile(
                                                folder = item,
                                                activeTheme = state.activeTheme,
                                                tokens = tokens,
                                                adaptiveBackgroundEnabled = state.themeAppState.adaptiveIconBackgroundEnabled,
                                                iconMappings = state.workspace.iconMappings,
                                                availableKeys = availableKeys,
                                                iconSize = state.gridConfig.iconSizeDp.dp,
                                                showLabel = state.gridConfig.showAppLabels,
                                                isDropTargetHighlighted = isHighlighted,
                                                loadIconBitmap = viewModel::loadIconBitmap,
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                        }
                                        is LauncherSlotItem.WidgetItem -> {
                                            LaminaAndroidWidgetCard(
                                                widgetItem = item,
                                                hostManager = viewModel.widgetHostManager,
                                                tokens = tokens,
                                                editMode = state.editMode,
                                                isDropTargetHighlighted = isHighlighted,
                                                onOpenResizeSheet = { viewModel.openWidgetResize(pageIndex, item.itemId) },
                                                onOpenConfigure = { viewModel.requestReconfigureWidget(item) },
                                                onRemoveWidget = { viewModel.removeWidget(pageIndex, item.itemId) },
                                            )
                                        }
                                    }

                                    DropdownMenu(
                                        expanded = menuExpanded,
                                        onDismissRequest = { menuExpanded = false },
                                        shape = RoundedCornerShape(18.dp),
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        tonalElevation = 0.dp,
                                        shadowElevation = 14.dp,
                                    ) {
                                        if (item is LauncherSlotItem.AppShortcut) {
                                            DropdownMenuItem(
                                                text = { Text("Launch ${item.cachedLabel}") },
                                                leadingIcon = { Icon(Icons.Rounded.Apps, contentDescription = null) },
                                                onClick = {
                                                    menuExpanded = false
                                                    viewModel.launchApp(item.packageName, item.activityName, item.cachedLabel)
                                                },
                                            )
                                            DropdownMenuItem(
                                                text = { Text("App Info") },
                                                leadingIcon = { Icon(Icons.Rounded.Info, contentDescription = null) },
                                                onClick = {
                                                    menuExpanded = false
                                                    viewModel.openAppInfo(item.packageName)
                                                },
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Move to Dock") },
                                                leadingIcon = { Icon(Icons.Rounded.OpenWith, contentDescription = null) },
                                                onClick = {
                                                    menuExpanded = false
                                                    viewModel.movePageAppToDock(pageIndex, item.itemId)
                                                },
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Create Folder Here") },
                                                leadingIcon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null) },
                                                onClick = {
                                                    menuExpanded = false
                                                    viewModel.createFolderFromShortcut(pageIndex, item.itemId)
                                                },
                                            )
                                            if ((state.activeTheme?.iconPackConfig?.icons?.size ?: 0) > 0) {
                                                DropdownMenuItem(
                                                    text = { Text("Map Custom Theme Icon") },
                                                    onClick = {
                                                        menuExpanded = false
                                                        viewModel.openIconMapper(item.componentKey)
                                                    },
                                                )
                                            }
                                        } else if (item is LauncherSlotItem.Folder) {
                                            DropdownMenuItem(
                                                text = { Text("Open Folder") },
                                                leadingIcon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null) },
                                                onClick = {
                                                    menuExpanded = false
                                                    viewModel.openFolder(pageIndex, item.itemId)
                                                },
                                            )
                                        } else if (item is LauncherSlotItem.WidgetItem) {
                                            DropdownMenuItem(
                                                text = { Text("Resize & Style Widget") },
                                                leadingIcon = { Icon(Icons.Rounded.OpenWith, contentDescription = null) },
                                                onClick = {
                                                    menuExpanded = false
                                                    viewModel.openWidgetResize(pageIndex, item.itemId)
                                                },
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Toggle Glass Backdrop") },
                                                onClick = {
                                                    menuExpanded = false
                                                    viewModel.toggleWidgetBackdrop(pageIndex, item.itemId)
                                                },
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Configure Widget") },
                                                leadingIcon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                                                onClick = {
                                                    menuExpanded = false
                                                    viewModel.requestReconfigureWidget(item)
                                                },
                                            )
                                        }

                                        if (itemIdx > 0) {
                                            DropdownMenuItem(
                                                text = { Text("Move Earlier") },
                                                onClick = {
                                                    menuExpanded = false
                                                    viewModel.movePageItem(pageIndex, item.itemId, pageIndex, itemIdx - 1)
                                                },
                                            )
                                        }
                                        if (itemIdx < items.lastIndex) {
                                            DropdownMenuItem(
                                                text = { Text("Move Later") },
                                                onClick = {
                                                    menuExpanded = false
                                                    viewModel.movePageItem(pageIndex, item.itemId, pageIndex, itemIdx + 1)
                                                },
                                            )
                                        }
                                        if (pageIndex + 1 < pages.size) {
                                            DropdownMenuItem(
                                                text = { Text("Move to Page ${pageIndex + 2}") },
                                                onClick = {
                                                    menuExpanded = false
                                                    viewModel.movePageItem(pageIndex, item.itemId, pageIndex + 1, null)
                                                },
                                            )
                                        }
                                        DropdownMenuItem(
                                            text = { Text(if (state.editMode) "Done Editing" else "Edit Home Screen") },
                                            leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                                            onClick = {
                                                menuExpanded = false
                                                viewModel.setEditMode(!state.editMode)
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Remove from Home Screen") },
                                            colors = MenuDefaults.itemColors(
                                                textColor = MaterialTheme.colorScheme.error,
                                                leadingIconColor = MaterialTheme.colorScheme.error,
                                            ),
                                            leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
                                            onClick = {
                                                menuExpanded = false
                                                if (item is LauncherSlotItem.WidgetItem) {
                                                    viewModel.removeWidget(pageIndex, item.itemId)
                                                } else {
                                                    viewModel.removeItemFromPage(pageIndex, item.itemId)
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 4. Page Dots + Quick Search / App Library Pills
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color.Black.copy(alpha = 0.28f),
                    border = BorderStroke(0.75.dp, tokens.glassBorderColor),
                    modifier = Modifier.clickable { viewModel.openDrawer(focusSearch = true) },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = "Search apps", tint = tokens.textOnWallpaper, modifier = Modifier.size(14.dp))
                        Text("Search", color = tokens.textOnWallpaper, fontSize = 11.sp, fontFamily = tokens.fontFamily)
                    }
                }

                Spacer(Modifier.width(12.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    pages.forEachIndexed { idx, _ ->
                        val activeDot = idx == pagerState.currentPage
                        val dotWidth by animateDpAsState(
                            targetValue = if (activeDot) 18.dp else 6.dp,
                            animationSpec = LaminaMotionEngine.dpSpring(motionProfile),
                            label = "pageDotWidth",
                        )
                        val dotColor by animateColorAsState(
                            targetValue = if (activeDot) tokens.accentColor else Color.White.copy(alpha = 0.45f),
                            label = "pageDotColor",
                        )
                        Box(
                            modifier = Modifier
                                .height(6.dp)
                                .width(dotWidth)
                                .clip(CircleShape)
                                .background(dotColor)
                                .clickable { scope.launch { pagerState.animateScrollToPage(idx) } },
                        )
                    }
                }

                Spacer(Modifier.width(12.dp))

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color.Black.copy(alpha = 0.28f),
                    border = BorderStroke(0.75.dp, tokens.glassBorderColor),
                    modifier = Modifier.clickable { viewModel.openDrawer(focusSearch = false) },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(Icons.Rounded.Apps, contentDescription = "App library", tint = tokens.textOnWallpaper, modifier = Modifier.size(14.dp))
                        Text("Apps", color = tokens.textOnWallpaper, fontSize = 11.sp, fontFamily = tokens.fontFamily)
                    }
                }
            }

            // 5. Floating Translucent Dock (Shared LaminaVisualTokens + API 31+ blur)
            LauncherFloatingDock(
                dockItems = state.workspace.dockItems.take(state.gridConfig.dockSlotCount),
                wallpaperSource = state.gridConfig.resolveWallpaperSource(),
                rootSizePx = rootSizePx,
                activeTheme = state.activeTheme,
                tokens = tokens,
                adaptiveBackgroundEnabled = state.themeAppState.adaptiveIconBackgroundEnabled,
                iconMappings = state.workspace.iconMappings,
                availableKeys = availableKeys,
                iconSizeDp = state.gridConfig.dockIconSizeDp,
                spacingDp = state.gridConfig.dockSpacingDp,
                editMode = state.editMode,
                draggingItemId = dragSession?.item?.itemId,
                hoveredDockIndex = hoveredDockIndex,
                currentPageIndex = pagerState.currentPage,
                loadIconBitmap = viewModel::loadIconBitmap,
                onDockBoundsChanged = { dockAreaBounds = it },
                onDockSlotBoundsChanged = { idx, rect -> dockSlotBounds[idx] = rect },
                onStartDragDockItem = { idx, dockItem, localOffset ->
                    val bounds = dockSlotBounds[idx]
                    val startPos = (bounds?.topLeft ?: Offset.Zero) + localOffset
                    dragPointerRoot = startPos
                    dragSession = ActiveDragSession(
                        sourcePageIndex = null,
                        sourceDockIndex = idx,
                        item = dockItem,
                        pointerRootPos = startPos,
                    )
                },
                onDragDockItem = { delta -> dragPointerRoot += delta },
                onEndDrag = { finishDrag() },
                onCancelDrag = { dragSession = null },
                onLaunchDockApp = { viewModel.launchApp(it.packageName, it.activityName, it.cachedLabel) },
                onMoveToPage = { itemId -> viewModel.moveDockItemToPage(itemId, pagerState.currentPage, null) },
                onRemoveFromDock = { itemId -> viewModel.removeDockItem(itemId) },
                onOpenAppInfo = { pkg -> viewModel.openAppInfo(pkg) },
                onOpenIconMapper = { key -> viewModel.openIconMapper(key) },
            )
        }

        // 6. Floating Drag Overlay
        val activeDrag = dragSession
        if (activeDrag != null) {
            val density = LocalDensity.current
            val haptics = LocalHapticFeedback.current
            val iconPx = with(density) { state.gridConfig.iconSizeDp.dp.toPx() }
            var pickedUp by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                pickedUp = true
            }
            val lift by animateFloatAsState(
                targetValue = if (pickedUp) 1f else 0f,
                animationSpec = spring(dampingRatio = 0.55f, stiffness = 520f),
                label = "dragLift",
            )
            Box(
                modifier = Modifier
                    .offset {
                        val local = dragPointerRoot - rootTopLeft
                        IntOffset(
                            (local.x - iconPx / 2f).roundToInt(),
                            (local.y - iconPx / 2f).roundToInt(),
                        )
                    }
                    .graphicsLayer {
                        val liftScale = 1f + 0.14f * lift
                        scaleX = liftScale
                        scaleY = liftScale
                    },
            ) {
                when (val dragged = activeDrag.item) {
                    is LauncherSlotItem.AppShortcut -> LauncherAppTile(
                        packageName = dragged.packageName,
                        activityName = dragged.activityName,
                        label = dragged.cachedLabel,
                        mappedThemeAsset = state.workspace.iconMappings[dragged.componentKey],
                        activeTheme = state.activeTheme,
                        tokens = tokens,
                        adaptiveBackgroundEnabled = state.themeAppState.adaptiveIconBackgroundEnabled,
                        isAvailable = dragged.componentKey in availableKeys,
                        iconSize = (state.gridConfig.iconSizeDp + 6).dp,
                        showLabel = false,
                        loadIconBitmap = viewModel::loadIconBitmap,
                    )
                    is LauncherSlotItem.Folder -> LauncherFolderTile(
                        folder = dragged,
                        activeTheme = state.activeTheme,
                        tokens = tokens,
                        adaptiveBackgroundEnabled = state.themeAppState.adaptiveIconBackgroundEnabled,
                        iconMappings = state.workspace.iconMappings,
                        availableKeys = availableKeys,
                        iconSize = (state.gridConfig.iconSizeDp + 6).dp,
                        showLabel = false,
                        loadIconBitmap = viewModel::loadIconBitmap,
                    )
                    is LauncherSlotItem.WidgetItem -> Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = tokens.glassContainerColor.copy(alpha = 0.85f),
                        border = BorderStroke(1.5.dp, tokens.accentColor),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Rounded.Widgets, contentDescription = null, tint = tokens.accentColor)
                            Text(
                                text = "${dragged.label} (${dragged.colSpan}×${dragged.rowSpan})",
                                color = tokens.textPrimary,
                                fontSize = 12.sp,
                                fontFamily = tokens.fontFamily,
                            )
                        }
                    }
                }
            }
        }

        // 7. Folder Modal
        val folderLoc = state.openFolderLocation
        if (folderLoc != null) {
            val (folderPageIdx, folderId) = folderLoc
            val folder = pages.getOrNull(folderPageIdx)?.items?.firstOrNull { it.itemId == folderId } as? LauncherSlotItem.Folder
            if (folder != null) {
                FolderModalOverlay(
                    folder = folder,
                    allApps = state.apps,
                    availableKeys = availableKeys,
                    iconMappings = state.workspace.iconMappings,
                    activeTheme = state.activeTheme,
                    tokens = tokens,
                    adaptiveBackgroundEnabled = state.themeAppState.adaptiveIconBackgroundEnabled,
                    loadIconBitmap = viewModel::loadIconBitmap,
                    onDismiss = { viewModel.closeFolder() },
                    onRename = { newTitle -> viewModel.renameFolder(folderPageIdx, folderId, newTitle) },
                    onLaunchApp = { shortcut -> viewModel.launchApp(shortcut.packageName, shortcut.activityName, shortcut.cachedLabel) },
                    onRemoveAppFromFolder = { appItemId, moveOut ->
                        viewModel.removeAppFromFolder(folderPageIdx, folderId, appItemId, moveOut)
                    },
                    onAddAppToFolder = { app -> viewModel.addAppToFolder(folderPageIdx, folderId, app) },
                    onOpenAppInfo = { pkg -> viewModel.openAppInfo(pkg) },
                )
            }
        }

        // 8. Slide-up App Drawer Overlay (Shared Motion Physics)
        AnimatedVisibility(
            visible = state.drawerOpen,
            enter = slideInVertically(
                animationSpec = LaminaMotionEngine.physicsSpec(motionProfile),
                initialOffsetY = { it / 2 },
            ) + fadeIn(animationSpec = LaminaMotionEngine.floatSpring(motionProfile)),
            exit = slideOutVertically(
                animationSpec = LaminaMotionEngine.physicsSpec(motionProfile),
                targetOffsetY = { it / 2 },
            ) + fadeOut(animationSpec = LaminaMotionEngine.floatSpring(motionProfile)),
        ) {
            AppDrawerOverlay(
                state = state,
                currentPageIndex = pagerState.currentPage,
                tokens = tokens,
                loadIconBitmap = viewModel::loadIconBitmap,
                onClose = { viewModel.closeDrawer() },
                onQueryChange = viewModel::updateDrawerQuery,
                onSelectSort = viewModel::updateDrawerSortOrder,
                onToggleSystemApps = viewModel::toggleIncludeSystemApps,
                onSelectCategory = viewModel::selectDrawerCategory,
                onLaunchApp = { app -> viewModel.launchApp(app.packageName, app.activityName, app.label) },
                onPinToPage = { app -> viewModel.addAppToHomePage(app, pagerState.currentPage) },
                onPinToDock = { app -> viewModel.addAppToDock(app) },
                onToggleFavorite = viewModel::toggleFavorite,
                onOpenIconMapper = viewModel::openIconMapper,
                onOpenAppInfo = viewModel::openAppInfo,
            )
        }

        // 9. Launcher Settings Sheet (includes Phase 2B & Phase 2C Controls)
        AnimatedVisibility(
            visible = state.settingsSheetOpen,
            enter = slideInVertically(
                animationSpec = LaminaMotionEngine.physicsSpec(motionProfile),
                initialOffsetY = { it },
            ) + fadeIn(animationSpec = LaminaMotionEngine.floatSpring(motionProfile)),
            exit = slideOutVertically(
                animationSpec = LaminaMotionEngine.physicsSpec(motionProfile),
                targetOffsetY = { it },
            ) + fadeOut(animationSpec = LaminaMotionEngine.floatSpring(motionProfile)),
        ) {
            LauncherSettingsSheet(
                state = state,
                onClose = { viewModel.closeSettingsSheet() },
                onRequestSetDefaultLauncher = onRequestSetDefaultLauncher,
                onOpenSystemHomeSettings = onOpenSystemHomeSettings,
                onOpenLaminaStudio = onOpenLaminaStudio,
                onUpdateGridConfig = viewModel::updateGridConfig,
                onUpdateGesturePrefs = viewModel::updateGesturePreferences,
                onPruneUnavailable = viewModel::pruneUnavailableItems,
                onResetLayout = viewModel::resetWorkspaceFromDiscovery,
                onApplyTheme = { id -> viewModel.applyThemeToLauncher(id) },
                onRestoreSnapshot = viewModel::restorePreviousThemeSnapshot,
                onResetThemeDefaults = viewModel::resetLauncherThemeToDefaults,
                onDarkModeChange = viewModel::setDarkModeOverride,
                onAccentOverrideChange = viewModel::setAccentOverride,
                onDynamicAccentChange = viewModel::setDynamicSystemAccent,
                onReducedEffectsChange = viewModel::setReducedEffectsMode,
                onAdaptiveIconBgChange = viewModel::setAdaptiveIconBackground,
                onOpenWidgetPicker = { viewModel.openWidgetPicker(pagerState.currentPage, currentWindowWidthDp) },
                onWidgetSpacingChange = viewModel::setWidgetSpacing,
                onMotionPresetChange = viewModel::setMotionPreset,
                onImmersiveBarsChange = { immersive ->
                    viewModel.setWindowBarAppearance(immersive, state.gridConfig.lightStatusBarIcons)
                },
                onOpenControlCenter = onOpenControlCenter,
            )
        }

        // 9B. System Android Widget Picker Overlay
        AnimatedVisibility(
            visible = state.widgetPickerOpen,
            enter = slideInVertically(
                animationSpec = LaminaMotionEngine.physicsSpec(motionProfile),
                initialOffsetY = { it / 2 },
            ) + fadeIn(animationSpec = LaminaMotionEngine.floatSpring(motionProfile)),
            exit = slideOutVertically(
                animationSpec = LaminaMotionEngine.physicsSpec(motionProfile),
                targetOffsetY = { it / 2 },
            ) + fadeOut(animationSpec = LaminaMotionEngine.floatSpring(motionProfile)),
        ) {
            WidgetPickerSheet(
                providers = state.widgetProviders,
                hostManager = viewModel.widgetHostManager,
                onSelectProvider = { descriptor ->
                    viewModel.requestAddWidget(descriptor, pagerState.currentPage)
                },
                onClose = { viewModel.closeWidgetPicker() },
            )
        }

        // 10. Custom Icon Mapping Dialog
        val mapTarget = state.iconMappingTargetKey
        if (mapTarget != null) {
            CustomIconMapperDialog(
                componentKey = mapTarget,
                activeTheme = state.activeTheme,
                onSelectAsset = { asset -> viewModel.setCustomIconMapping(mapTarget, asset) },
                onDismiss = { viewModel.closeIconMapper() },
            )
        }

        // 11. Android Widget Resize & Style Dialog
        val resizeTarget = state.widgetResizeTarget
        if (resizeTarget != null) {
            val (wPageIdx, wItemId) = resizeTarget
            val targetWidget = pages.getOrNull(wPageIdx)?.items?.firstOrNull {
                it.itemId == wItemId
            } as? LauncherSlotItem.WidgetItem
            if (targetWidget != null) {
                val maxCols = adaptiveGridColumns
                AlertDialog(
                    onDismissRequest = { viewModel.closeWidgetResize() },
                    title = { Text("Widget Size & Style: ${targetWidget.label}") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Columns (${targetWidget.colSpan})")
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            val (c, r) = WidgetLayoutEngine.clampWidgetSpan(
                                                targetWidget,
                                                targetWidget.colSpan - 1,
                                                targetWidget.rowSpan,
                                                maxCols,
                                            )
                                            viewModel.resizeWidget(wPageIdx, wItemId, c, r, adaptiveGridColumns)
                                        },
                                        enabled = targetWidget.resizableHorizontal && targetWidget.colSpan > targetWidget.minColSpan,
                                    ) { Text("-") }
                                    OutlinedButton(
                                        onClick = {
                                            val (c, r) = WidgetLayoutEngine.clampWidgetSpan(
                                                targetWidget,
                                                targetWidget.colSpan + 1,
                                                targetWidget.rowSpan,
                                                maxCols,
                                            )
                                            viewModel.resizeWidget(wPageIdx, wItemId, c, r, adaptiveGridColumns)
                                        },
                                        enabled = targetWidget.resizableHorizontal && targetWidget.colSpan < maxCols,
                                    ) { Text("+") }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Rows (${targetWidget.rowSpan})")
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            val (c, r) = WidgetLayoutEngine.clampWidgetSpan(
                                                targetWidget,
                                                targetWidget.colSpan,
                                                targetWidget.rowSpan - 1,
                                                maxCols,
                                            )
                                            viewModel.resizeWidget(wPageIdx, wItemId, c, r, adaptiveGridColumns)
                                        },
                                        enabled = targetWidget.resizableVertical && targetWidget.rowSpan > targetWidget.minRowSpan,
                                    ) { Text("-") }
                                    OutlinedButton(
                                        onClick = {
                                            val (c, r) = WidgetLayoutEngine.clampWidgetSpan(
                                                targetWidget,
                                                targetWidget.colSpan,
                                                targetWidget.rowSpan + 1,
                                                maxCols,
                                            )
                                            viewModel.resizeWidget(wPageIdx, wItemId, c, r, adaptiveGridColumns)
                                        },
                                        enabled = targetWidget.resizableVertical && targetWidget.rowSpan < 4,
                                    ) { Text("+") }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Lamina Glass Backdrop")
                                Switch(
                                    checked = targetWidget.backgroundTintEnabled,
                                    onCheckedChange = { viewModel.toggleWidgetBackdrop(wPageIdx, wItemId) },
                                )
                            }
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { viewModel.removeWidget(wPageIdx, wItemId) }) {
                            Text("Remove")
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { viewModel.closeWidgetResize() }) {
                            Text("Done")
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun LauncherWallpaperBackdrop(
    theme: InstalledTheme?,
    tokens: LaminaVisualTokens,
    wallpaperSource: LauncherWallpaperSource,
) {
    val context = LocalContext.current
    if (wallpaperSource == LauncherWallpaperSource.SYSTEM_WALLPAPER) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.14f)),
        )
        return
    }

    val homeFile = theme?.let(ThemeAssetResolver::resolveHomeWallpaperFile)
    Box(modifier = Modifier.fillMaxSize()) {
        if (homeFile != null) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(homeFile)
                    .decoderFactory(SvgDecoder.Factory())
                    .build(),
                contentDescription = "Launcher theme wallpaper",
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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (tokens.isDark) 0.22f else 0.14f)),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LauncherFloatingDock(
    dockItems: List<LauncherSlotItem.AppShortcut>,
    wallpaperSource: LauncherWallpaperSource,
    rootSizePx: IntSize,
    activeTheme: InstalledTheme?,
    tokens: LaminaVisualTokens,
    adaptiveBackgroundEnabled: Boolean,
    iconMappings: Map<String, String>,
    availableKeys: Set<String>,
    iconSizeDp: Int,
    spacingDp: Int,
    editMode: Boolean,
    draggingItemId: String?,
    hoveredDockIndex: Int?,
    currentPageIndex: Int,
    loadIconBitmap: suspend (String, String) -> Bitmap?,
    onDockBoundsChanged: (Rect) -> Unit,
    onDockSlotBoundsChanged: (Int, Rect) -> Unit,
    onStartDragDockItem: (Int, LauncherSlotItem.AppShortcut, Offset) -> Unit,
    onDragDockItem: (Offset) -> Unit,
    onEndDrag: () -> Unit,
    onCancelDrag: () -> Unit,
    onLaunchDockApp: (LauncherSlotItem.AppShortcut) -> Unit,
    onMoveToPage: (String) -> Unit,
    onRemoveFromDock: (String) -> Unit,
    onOpenAppInfo: (String) -> Unit,
    onOpenIconMapper: (String) -> Unit,
) {
    val adaptedBorder = if (hoveredDockIndex != null) {
        BorderStroke(2.dp, tokens.accentColor)
    } else {
        BorderStroke(1.dp, tokens.glassBorderColor)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .onGloballyPositioned { onDockBoundsChanged(it.boundsInRoot()) },
    ) {
        var panelOrigin by remember { mutableStateOf(IntOffset.Zero) }
        val glassDensity = LocalDensity.current
        Box(
            modifier = Modifier
                .matchParentSize()
                .clip(RoundedCornerShape(tokens.dockCornerRadius))
                .onGloballyPositioned { coords ->
                    val p = coords.positionInRoot()
                    panelOrigin = IntOffset(p.x.roundToInt(), p.y.roundToInt())
                },
        ) {
            // Real frosted glass: a blurred, screen-aligned copy of the wallpaper shows through the panel.
            // Needs Android 12+ (RenderEffect); older versions fall back to the tinted panel below.
            if (tokens.supportsRealBlur && tokens.blurRadiusDp > 0.dp && rootSizePx.width > 0) {
                Box(
                    modifier = Modifier
                        .wrapContentSize(Alignment.TopStart, unbounded = true)
                        .size(
                            width = with(glassDensity) { rootSizePx.width.toDp() },
                            height = with(glassDensity) { rootSizePx.height.toDp() },
                        )
                        .offset { IntOffset(-panelOrigin.x, -panelOrigin.y) }
                        .blur(tokens.blurRadiusDp, BlurredEdgeTreatment.Unbounded),
                ) {
                    LauncherWallpaperBackdrop(
                        theme = activeTheme,
                        tokens = tokens,
                        wallpaperSource = wallpaperSource,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = if (tokens.isDark) 0.10f else 0.22f),
                                Color.Transparent,
                            ),
                        ),
                    )
                    .background(tokens.dockContainerColor),
            )
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(tokens.dockCornerRadius),
            color = Color.Transparent,
            border = adaptedBorder,
            shadowElevation = tokens.shadowElevation,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(spacingDp.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (dockItems.isEmpty()) {
                    Text(
                        text = "Pin favorite apps to Dock from the App Library",
                        color = tokens.textSecondary,
                        fontSize = 12.sp,
                        fontFamily = tokens.fontFamily,
                    )
                } else {
                    dockItems.forEachIndexed { idx, dockItem ->
                        var menuOpen by remember { mutableStateOf(false) }
                        val isDraggingThis = draggingItemId == dockItem.itemId
                        Box(
                            modifier = Modifier
                                .alpha(if (isDraggingThis) 0.25f else 1f)
                                .onGloballyPositioned { onDockSlotBoundsChanged(idx, it.boundsInRoot()) }
                                .then(
                                    if (editMode) {
                                        Modifier.pointerInput(dockItem.itemId, idx) {
                                            detectDragGestures(
                                                onDragStart = { local -> onStartDragDockItem(idx, dockItem, local) },
                                                onDrag = { change, delta ->
                                                    change.consume()
                                                    onDragDockItem(delta)
                                                },
                                                onDragEnd = onEndDrag,
                                                onDragCancel = onCancelDrag,
                                            )
                                        }
                                    } else {
                                        Modifier
                                    },
                                )
                                .combinedClickable(
                                    onClick = { if (!editMode) onLaunchDockApp(dockItem) },
                                    onLongClick = { menuOpen = true },
                                ),
                        ) {
                            LauncherAppIconGraphic(
                                packageName = dockItem.packageName,
                                activityName = dockItem.activityName,
                                label = dockItem.cachedLabel,
                                mappedThemeAsset = iconMappings[dockItem.componentKey],
                                activeTheme = activeTheme,
                                tokens = tokens,
                                adaptiveBackgroundEnabled = adaptiveBackgroundEnabled,
                                isAvailable = dockItem.componentKey in availableKeys,
                                iconSize = iconSizeDp.dp,
                                loadIconBitmap = loadIconBitmap,
                            )

                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text("Launch ${dockItem.cachedLabel}") },
                                    onClick = {
                                        menuOpen = false
                                        onLaunchDockApp(dockItem)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Move to Page ${currentPageIndex + 1}") },
                                    onClick = {
                                        menuOpen = false
                                        onMoveToPage(dockItem.itemId)
                                    },
                                )
                                if ((activeTheme?.iconPackConfig?.icons?.size ?: 0) > 0) {
                                    DropdownMenuItem(
                                        text = { Text("Map Custom Theme Icon") },
                                        onClick = {
                                            menuOpen = false
                                            onOpenIconMapper(dockItem.componentKey)
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("App Info") },
                                    onClick = {
                                        menuOpen = false
                                        onOpenAppInfo(dockItem.packageName)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Remove from Dock") },
                                    onClick = {
                                        menuOpen = false
                                        onRemoveFromDock(dockItem.itemId)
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
