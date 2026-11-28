package org.lamina.android.feature.launcher

import android.content.Context
import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.lamina.android.core.database.LaminaPreferencesDataStore
import org.lamina.android.core.database.LauncherRepository
import org.lamina.android.core.database.ThemeRepository
import org.lamina.android.core.model.ActiveThemeApplicationState
import org.lamina.android.core.model.DefaultHomeRoleStatus
import org.lamina.android.core.model.InstalledTheme
import org.lamina.android.core.model.LaminaAppSettings
import org.lamina.android.core.model.LauncherAppInfo
import org.lamina.android.core.model.LauncherDrawerSortOrder
import org.lamina.android.core.model.LauncherGestureAction
import org.lamina.android.core.model.LauncherGesturePreferences
import org.lamina.android.core.model.LauncherGridConfig
import org.lamina.android.core.model.LauncherWorkspaceState
import org.lamina.android.core.model.ThemeApplyComponentSelection
import org.lamina.android.core.themeengine.ThemeApplicationEngine
import org.lamina.android.core.themeengine.ThemeApplicationResult
import org.lamina.android.core.widgetengine.LaminaWidgetHostManager
import org.lamina.android.core.widgetengine.WidgetBindOutcome
import org.lamina.android.core.widgetengine.WidgetLayoutEngine
import org.lamina.android.core.widgetengine.WidgetProviderDescriptor
import javax.inject.Inject

sealed class LauncherHostEvent {
    data object JumpToFirstPage : LauncherHostEvent()
    data object OpenLaminaStudio : LauncherHostEvent()
    data object SwitchDefaultLauncher : LauncherHostEvent()
    data object OpenControlCenter : LauncherHostEvent()
    data object OpenNotificationsCompanion : LauncherHostEvent()
    data class RequestWidgetBind(
        val appWidgetId: Int,
        val descriptor: WidgetProviderDescriptor,
    ) : LauncherHostEvent()

    data class LaunchWidgetConfigure(
        val appWidgetId: Int,
        val descriptor: WidgetProviderDescriptor,
    ) : LauncherHostEvent()
}

data class LauncherUiState(
    val apps: List<LauncherAppInfo> = emptyList(),
    val appsByKey: Map<String, LauncherAppInfo> = emptyMap(),
    val drawerApps: List<LauncherAppInfo> = emptyList(),
    val drawerCategories: List<String> = listOf("All"),
    val workspace: LauncherWorkspaceState = LauncherWorkspaceState(),
    val gridConfig: LauncherGridConfig = LauncherGridConfig(),
    val gesturePrefs: LauncherGesturePreferences = LauncherGesturePreferences(),
    val appSettings: LaminaAppSettings = LaminaAppSettings(),
    val activeTheme: InstalledTheme? = null,
    val availableThemes: List<InstalledTheme> = emptyList(),
    val themeAppState: ActiveThemeApplicationState = ActiveThemeApplicationState(),
    val homeRoleStatus: DefaultHomeRoleStatus = DefaultHomeRoleStatus(false, null, false, ""),
    val widgetProviders: List<WidgetProviderDescriptor> = emptyList(),
    val unavailableWidgetIds: Set<Int> = emptySet(),
    val drawerOpen: Boolean = false,
    val drawerSearchQuery: String = "",
    val focusDrawerSearch: Boolean = false,
    val includeSystemAppsInDrawer: Boolean = true,
    val selectedDrawerCategory: String = "All",
    val editMode: Boolean = false,
    val openFolderLocation: Pair<Int, String>? = null,
    val settingsSheetOpen: Boolean = false,
    val widgetPickerOpen: Boolean = false,
    val widgetResizeTarget: Pair<Int, String>? = null,
    val iconMappingTargetKey: String? = null,
    val statusBanner: String? = null,
)

private data class LauncherOverlayState(
    val drawerOpen: Boolean = false,
    val drawerQuery: String = "",
    val focusSearch: Boolean = false,
    val includeSystem: Boolean = true,
    val categoryFilter: String = "All",
    val editMode: Boolean = false,
    val openFolder: Pair<Int, String>? = null,
    val settingsOpen: Boolean = false,
    val widgetPickerOpen: Boolean = false,
    val widgetResizeTarget: Pair<Int, String>? = null,
    val iconMappingKey: String? = null,
    val statusBanner: String? = null,
)

@HiltViewModel
class LauncherViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val appDiscovery: AppDiscoveryGateway,
    private val launcherRepository: LauncherRepository,
    private val themeRepository: ThemeRepository,
    private val preferences: LaminaPreferencesDataStore,
    private val themeApplicationEngine: ThemeApplicationEngine,
    val widgetHostManager: LaminaWidgetHostManager,
) : ViewModel() {

    private val overlayFlow = MutableStateFlow(LauncherOverlayState())
    private val roleStatusFlow = MutableStateFlow(HomeRoleHelper.inspectHomeRoleStatus(context))
    private var pendingWidgetTargetPageIndex: Int = 0
    private var pendingWidgetGridColumns: Int = 4

    private val _hostEvents = MutableSharedFlow<LauncherHostEvent>(extraBufferCapacity = 8)
    val hostEvents: SharedFlow<LauncherHostEvent> = _hostEvents.asSharedFlow()

    private val persistentDataFlow = combine(
        appDiscovery.appsFlow,
        launcherRepository.workspaceFlow,
        preferences.launcherGridConfigFlow,
        preferences.launcherGesturesFlow,
        themeRepository.themesFlow,
    ) { apps, workspace, gridConfig, gestures, themes ->
        PersistentBundle(
            apps = apps,
            workspace = workspace,
            gridConfig = gridConfig,
            gestures = gestures,
            themes = themes,
        )
    }

    private val preferencesBundleFlow = combine(
        preferences.settingsFlow,
        themeApplicationEngine.applicationStateFlow,
        widgetHostManager.providersFlow,
    ) { settings, appState, providers ->
        Triple(settings, appState, providers)
    }

    val uiState: StateFlow<LauncherUiState> = combine(
        persistentDataFlow,
        preferencesBundleFlow,
        overlayFlow,
        roleStatusFlow,
    ) { persistent, (appSettings, themeAppState, widgetProviders), overlay, roleStatus ->
        val appsByKey = persistent.apps.associateBy { it.componentKey }
        val sortOrder = persistent.gridConfig.resolveSortOrder()
        val favSet = persistent.workspace.favoriteComponentKeys.toSet()
        val drawerApps = LauncherStateEngine.filterAndSortDrawerApps(
            apps = persistent.apps,
            query = overlay.drawerQuery,
            sortOrder = sortOrder,
            favoriteKeys = favSet,
            recentLaunchEpochs = persistent.workspace.recentLaunchEpochs,
            includeSystemApps = overlay.includeSystem,
            categoryFilter = overlay.categoryFilter,
        )
        val categories = listOf("All") + persistent.apps.map { it.category }.distinct().sorted()

        val appliedTheme = when {
            !themeAppState.activeAppliedThemeId.isNullOrBlank() ->
                persistent.themes.firstOrNull { it.packageId == themeAppState.activeAppliedThemeId }
            themeAppState.lastAppliedEpochMs > 0L -> null
            else -> persistent.themes.firstOrNull { it.isActive } ?: persistent.themes.firstOrNull()
        }

        val widgetAvailability = WidgetLayoutEngine.partitionUnavailableWidgets(persistent.workspace) { widgetId ->
            widgetHostManager.getAppWidgetInfo(widgetId) != null
        }

        LauncherUiState(
            apps = persistent.apps,
            appsByKey = appsByKey,
            drawerApps = drawerApps,
            drawerCategories = categories,
            workspace = persistent.workspace,
            gridConfig = persistent.gridConfig,
            gesturePrefs = persistent.gestures,
            appSettings = appSettings,
            activeTheme = appliedTheme,
            availableThemes = persistent.themes,
            themeAppState = themeAppState,
            homeRoleStatus = roleStatus,
            widgetProviders = widgetProviders,
            unavailableWidgetIds = widgetAvailability.unavailableWidgetIds,
            drawerOpen = overlay.drawerOpen,
            drawerSearchQuery = overlay.drawerQuery,
            focusDrawerSearch = overlay.focusSearch,
            includeSystemAppsInDrawer = overlay.includeSystem,
            selectedDrawerCategory = overlay.categoryFilter,
            editMode = overlay.editMode,
            openFolderLocation = overlay.openFolder,
            settingsSheetOpen = overlay.settingsOpen,
            widgetPickerOpen = overlay.widgetPickerOpen,
            widgetResizeTarget = overlay.widgetResizeTarget,
            iconMappingTargetKey = overlay.iconMappingKey,
            statusBanner = overlay.statusBanner,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LauncherUiState(),
    )

    init {
        viewModelScope.launch {
            themeRepository.ensureSamplePresetsSeeded()
            val discovered = appDiscovery.refreshDiscoveredApps()
            val grid = preferences.launcherGridConfigFlow
            // Initialize workspace on first discovery, or reconcile updated labels
            launcherRepository.mutateWorkspace { current ->
                LauncherStateEngine.initializeFromDiscoveryIfNeeded(
                    workspace = current,
                    discoveredApps = discovered,
                    gridCapacityPerPage = 16,
                    dockSlotCount = 4,
                )
            }
            // Observe subsequent package changes to keep cached labels fresh
            appDiscovery.appsFlow.collect { updatedApps ->
                if (updatedApps.isNotEmpty()) {
                    launcherRepository.mutateWorkspace { current ->
                        LauncherStateEngine.initializeFromDiscoveryIfNeeded(
                            workspace = current,
                            discoveredApps = updatedApps,
                        )
                    }
                }
            }
            @Suppress("UNUSED_VARIABLE")
            val unused = grid
        }
    }

    fun refreshRoleAndApps() {
        roleStatusFlow.value = HomeRoleHelper.inspectHomeRoleStatus(context)
        viewModelScope.launch {
            appDiscovery.refreshDiscoveredApps()
        }
    }

    suspend fun loadIconBitmap(packageName: String, activityName: String): Bitmap? =
        appDiscovery.loadAppIconBitmap(packageName, activityName)

    fun launchApp(packageName: String, activityName: String, fallbackLabel: String) {
        when (val res = appDiscovery.launchApplication(packageName, activityName, fallbackLabel)) {
            is AppLaunchResult.Launched -> {
                val now = System.currentTimeMillis()
                viewModelScope.launch {
                    launcherRepository.mutateWorkspace {
                        LauncherStateEngine.recordAppLaunch(it, res.componentKey, now)
                    }
                }
                overlayFlow.value = overlayFlow.value.copy(
                    drawerOpen = false,
                    focusSearch = false,
                    openFolder = null,
                    editMode = false,
                )
            }
            is AppLaunchResult.Unavailable -> {
                overlayFlow.value = overlayFlow.value.copy(statusBanner = res.reason)
            }
        }
    }

    fun openAppInfo(packageName: String) {
        val opened = appDiscovery.openApplicationInfo(packageName)
        if (!opened) {
            overlayFlow.value = overlayFlow.value.copy(statusBanner = "Unable to open Android App Info for $packageName.")
        }
    }

    fun pruneUnavailableItems() {
        viewModelScope.launch {
            val latest = appDiscovery.refreshDiscoveredApps()
            launcherRepository.mutateWorkspace {
                LauncherStateEngine.pruneUnavailableApps(it, latest)
            }
            overlayFlow.value = overlayFlow.value.copy(statusBanner = "Cleaned unavailable/removed app shortcuts from layout.")
        }
    }

    fun addAppToHomePage(app: LauncherAppInfo, pageIndex: Int) {
        viewModelScope.launch {
            launcherRepository.mutateWorkspace {
                LauncherStateEngine.addAppToPage(it, app, pageIndex)
            }
            overlayFlow.value = overlayFlow.value.copy(statusBanner = "Added \"${app.label}\" to Page ${pageIndex + 1}.")
        }
    }

    fun addAppToDock(app: LauncherAppInfo) {
        val maxDock = uiState.value.gridConfig.dockSlotCount
        viewModelScope.launch {
            launcherRepository.mutateWorkspace {
                LauncherStateEngine.addAppToDock(it, app, maxDock)
            }
            overlayFlow.value = overlayFlow.value.copy(statusBanner = "Pinned \"${app.label}\" to Dock.")
        }
    }

    fun removeItemFromPage(pageIndex: Int, itemId: String) {
        viewModelScope.launch {
            launcherRepository.mutateWorkspace {
                LauncherStateEngine.removeItemFromPage(it, pageIndex, itemId)
            }
        }
    }

    fun movePageItem(
        sourcePageIndex: Int,
        itemId: String,
        targetPageIndex: Int,
        targetIndex: Int? = null,
    ) {
        viewModelScope.launch {
            launcherRepository.mutateWorkspace {
                LauncherStateEngine.moveItemWithinOrAcrossPages(
                    workspace = it,
                    sourcePageIndex = sourcePageIndex,
                    itemId = itemId,
                    targetPageIndex = targetPageIndex,
                    targetIndex = targetIndex,
                )
            }
        }
    }

    fun movePageAppToDock(sourcePageIndex: Int, itemId: String, targetDockIndex: Int? = null) {
        val maxDock = uiState.value.gridConfig.dockSlotCount
        viewModelScope.launch {
            launcherRepository.mutateWorkspace {
                LauncherStateEngine.movePageAppToDock(
                    workspace = it,
                    sourcePageIndex = sourcePageIndex,
                    itemId = itemId,
                    targetDockIndex = targetDockIndex,
                    maxDockSlots = maxDock,
                )
            }
        }
    }

    fun moveDockItemToPage(dockItemId: String, targetPageIndex: Int, targetIndex: Int? = null) {
        viewModelScope.launch {
            launcherRepository.mutateWorkspace {
                LauncherStateEngine.moveDockItemToPage(it, dockItemId, targetPageIndex, targetIndex)
            }
        }
    }

    fun reorderDockItem(dockItemId: String, targetIndex: Int) {
        viewModelScope.launch {
            launcherRepository.mutateWorkspace {
                LauncherStateEngine.reorderDockItem(it, dockItemId, targetIndex)
            }
        }
    }

    fun removeDockItem(dockItemId: String) {
        viewModelScope.launch {
            launcherRepository.mutateWorkspace {
                LauncherStateEngine.removeDockItem(it, dockItemId)
            }
        }
    }

    fun dropShortcutOntoItem(
        sourcePageIndex: Int?,
        sourceDockItemId: String?,
        draggedItemId: String,
        targetPageIndex: Int,
        targetItemId: String,
    ) {
        viewModelScope.launch {
            launcherRepository.mutateWorkspace {
                LauncherStateEngine.dropShortcutOntoItem(
                    workspace = it,
                    sourcePageIndex = sourcePageIndex,
                    sourceDockItemId = sourceDockItemId,
                    draggedItemId = draggedItemId,
                    targetPageIndex = targetPageIndex,
                    targetItemId = targetItemId,
                )
            }
        }
    }

    fun createFolderFromShortcut(pageIndex: Int, itemId: String, folderTitle: String = "Folder") {
        viewModelScope.launch {
            launcherRepository.mutateWorkspace {
                LauncherStateEngine.createFolderFromShortcut(it, pageIndex, itemId, folderTitle)
            }
        }
    }

    fun addAppToFolder(pageIndex: Int, folderId: String, app: LauncherAppInfo) {
        viewModelScope.launch {
            launcherRepository.mutateWorkspace {
                LauncherStateEngine.addAppToFolder(it, pageIndex, folderId, app)
            }
        }
    }

    fun renameFolder(pageIndex: Int, folderId: String, newTitle: String) {
        viewModelScope.launch {
            launcherRepository.mutateWorkspace {
                LauncherStateEngine.renameFolder(it, pageIndex, folderId, newTitle)
            }
        }
    }

    fun removeAppFromFolder(pageIndex: Int, folderId: String, appItemId: String, moveOutToPage: Boolean) {
        viewModelScope.launch {
            val updated = launcherRepository.mutateWorkspace {
                LauncherStateEngine.removeAppFromFolder(it, pageIndex, folderId, appItemId, moveOutToPage)
            }
            val stillExists = updated.pages.getOrNull(pageIndex)?.items?.any { it.itemId == folderId } == true
            if (!stillExists) {
                overlayFlow.value = overlayFlow.value.copy(openFolder = null)
            }
        }
    }

    fun reorderAppInsideFolder(pageIndex: Int, folderId: String, appItemId: String, targetIndex: Int) {
        viewModelScope.launch {
            launcherRepository.mutateWorkspace {
                LauncherStateEngine.reorderAppInsideFolder(it, pageIndex, folderId, appItemId, targetIndex)
            }
        }
    }

    fun addPage() {
        viewModelScope.launch {
            launcherRepository.mutateWorkspace {
                LauncherStateEngine.addPage(it)
            }
        }
    }

    fun removeEmptyPage(pageIndex: Int) {
        viewModelScope.launch {
            val before = uiState.value.workspace.pages.size
            val after = launcherRepository.mutateWorkspace {
                LauncherStateEngine.removePageIfEmptyOrSafe(it, pageIndex)
            }.pages.size
            if (after == before && uiState.value.workspace.pages.getOrNull(pageIndex)?.items?.isNotEmpty() == true) {
                overlayFlow.value = overlayFlow.value.copy(statusBanner = "Remove or move apps off Page ${pageIndex + 1} before deleting it.")
            }
        }
    }

    fun openIconMapper(componentKey: String) {
        overlayFlow.value = overlayFlow.value.copy(iconMappingKey = componentKey)
    }

    fun closeIconMapper() {
        overlayFlow.value = overlayFlow.value.copy(iconMappingKey = null)
    }

    fun setCustomIconMapping(componentKey: String, relativeAssetPath: String?) {
        viewModelScope.launch {
            themeApplicationEngine.setManualIconOverride(componentKey, relativeAssetPath)
            overlayFlow.value = overlayFlow.value.copy(
                iconMappingKey = null,
                statusBanner = if (relativeAssetPath == null) {
                    "Restored original Android icon for app."
                } else {
                    "Saved manual icon override inside Lamina Launcher."
                },
            )
        }
    }

    fun toggleFavorite(componentKey: String) {
        viewModelScope.launch {
            launcherRepository.mutateWorkspace {
                LauncherStateEngine.toggleFavorite(it, componentKey)
            }
        }
    }

    fun updateGridConfig(transform: (LauncherGridConfig) -> LauncherGridConfig) {
        val next = transform(uiState.value.gridConfig)
        viewModelScope.launch {
            preferences.updateLauncherGridConfig(next)
        }
    }

    fun updateGesturePreferences(transform: (LauncherGesturePreferences) -> LauncherGesturePreferences) {
        val next = transform(uiState.value.gesturePrefs)
        viewModelScope.launch {
            preferences.updateLauncherGestures(next)
        }
    }

    fun updateDrawerQuery(query: String) {
        overlayFlow.value = overlayFlow.value.copy(drawerQuery = query)
    }

    fun updateDrawerSortOrder(sortOrder: LauncherDrawerSortOrder) {
        updateGridConfig { it.copy(drawerSortOrder = sortOrder.name) }
    }

    fun toggleIncludeSystemApps() {
        overlayFlow.value = overlayFlow.value.copy(includeSystem = !overlayFlow.value.includeSystem)
    }

    fun selectDrawerCategory(category: String) {
        overlayFlow.value = overlayFlow.value.copy(categoryFilter = category)
    }

    fun openDrawer(focusSearch: Boolean = false) {
        overlayFlow.value = overlayFlow.value.copy(
            drawerOpen = true,
            focusSearch = focusSearch,
            openFolder = null,
            settingsOpen = false,
        )
    }

    fun closeDrawer() {
        overlayFlow.value = overlayFlow.value.copy(drawerOpen = false, focusSearch = false, drawerQuery = "")
    }

    fun openFolder(pageIndex: Int, folderId: String) {
        overlayFlow.value = overlayFlow.value.copy(openFolder = pageIndex to folderId)
    }

    fun closeFolder() {
        overlayFlow.value = overlayFlow.value.copy(openFolder = null)
    }

    fun setEditMode(enabled: Boolean) {
        overlayFlow.value = overlayFlow.value.copy(editMode = enabled)
    }

    fun openSettingsSheet() {
        overlayFlow.value = overlayFlow.value.copy(settingsOpen = true)
    }

    fun closeSettingsSheet() {
        overlayFlow.value = overlayFlow.value.copy(settingsOpen = false)
    }

    fun dismissBanner() {
        overlayFlow.value = overlayFlow.value.copy(statusBanner = null)
    }

    fun resetWorkspaceFromDiscovery() {
        viewModelScope.launch {
            val apps = appDiscovery.refreshDiscoveredApps()
            val grid = uiState.value.gridConfig
            launcherRepository.saveWorkspace(
                LauncherStateEngine.initializeFromDiscoveryIfNeeded(
                    workspace = LauncherWorkspaceState(),
                    discoveredApps = apps,
                    gridCapacityPerPage = grid.gridColumns * grid.gridRows,
                    dockSlotCount = grid.dockSlotCount,
                ),
            )
            overlayFlow.value = overlayFlow.value.copy(
                openFolder = null,
                editMode = false,
                statusBanner = "Launcher layout reset from installed Android apps.",
            )
        }
    }

    fun openWidgetPicker(
        targetPageIndex: Int = 0,
        windowWidthDp: Int = context.resources.configuration.screenWidthDp,
    ) {
        pendingWidgetTargetPageIndex = targetPageIndex.coerceAtLeast(0)
        pendingWidgetGridColumns = AdaptiveLauncherLayout.gridColumns(
            windowWidthDp,
            uiState.value.gridConfig.gridColumns,
        )
        overlayFlow.value = overlayFlow.value.copy(
            widgetPickerOpen = true,
            settingsOpen = false,
            drawerOpen = false,
            openFolder = null,
        )
        viewModelScope.launch {
            widgetHostManager.refreshInstalledProviders(pendingWidgetGridColumns)
        }
    }

    fun closeWidgetPicker() {
        overlayFlow.value = overlayFlow.value.copy(widgetPickerOpen = false)
    }

    fun requestAddWidget(descriptor: WidgetProviderDescriptor, pageIndex: Int = pendingWidgetTargetPageIndex) {
        pendingWidgetTargetPageIndex = pageIndex.coerceAtLeast(0)
        when (val outcome = widgetHostManager.allocateAndAttemptBind(descriptor)) {
            is WidgetBindOutcome.BoundReady -> {
                if (outcome.needsUserConfiguration) {
                    _hostEvents.tryEmit(LauncherHostEvent.LaunchWidgetConfigure(outcome.appWidgetId, descriptor))
                } else {
                    finalizeWidgetInsertion(outcome.appWidgetId, descriptor)
                }
            }
            is WidgetBindOutcome.NeedsSystemBindPermission -> {
                _hostEvents.tryEmit(LauncherHostEvent.RequestWidgetBind(outcome.appWidgetId, descriptor))
            }
            is WidgetBindOutcome.Failed -> {
                overlayFlow.value = overlayFlow.value.copy(
                    widgetPickerOpen = false,
                    statusBanner = outcome.reason,
                )
            }
        }
    }

    fun onSystemWidgetBindResult(
        appWidgetId: Int,
        descriptor: WidgetProviderDescriptor,
        granted: Boolean,
    ) {
        if (!granted) {
            widgetHostManager.deleteAppWidgetId(appWidgetId)
            overlayFlow.value = overlayFlow.value.copy(
                widgetPickerOpen = false,
                statusBanner = "System AppWidget permission was not granted for \"${descriptor.label}\".",
            )
            return
        }
        if (descriptor.hasConfigureActivity && !descriptor.configureOptional) {
            _hostEvents.tryEmit(LauncherHostEvent.LaunchWidgetConfigure(appWidgetId, descriptor))
        } else {
            finalizeWidgetInsertion(appWidgetId, descriptor)
        }
    }

    fun onWidgetConfigureResult(
        appWidgetId: Int,
        descriptor: WidgetProviderDescriptor,
        ok: Boolean,
    ) {
        val alreadyOnWorkspace = uiState.value.workspace.pages.any { page ->
            page.items.any { it is org.lamina.android.core.model.LauncherSlotItem.WidgetItem && it.appWidgetId == appWidgetId }
        }
        if (alreadyOnWorkspace) {
            overlayFlow.value = overlayFlow.value.copy(
                statusBanner = if (ok) "Updated \"${descriptor.label}\" widget settings." else null,
            )
            return
        }
        if (ok) {
            finalizeWidgetInsertion(appWidgetId, descriptor)
        } else {
            widgetHostManager.deleteAppWidgetId(appWidgetId)
            overlayFlow.value = overlayFlow.value.copy(
                widgetPickerOpen = false,
                statusBanner = "Widget configuration cancelled before adding \"${descriptor.label}\".",
            )
        }
    }

    fun requestReconfigureWidget(widgetItem: org.lamina.android.core.model.LauncherSlotItem.WidgetItem) {
        val descriptor = uiState.value.widgetProviders.firstOrNull {
            it.providerPackage == widgetItem.providerPackage && it.providerClass == widgetItem.providerClass
        } ?: WidgetProviderDescriptor(
            providerPackage = widgetItem.providerPackage,
            providerClass = widgetItem.providerClass,
            appName = widgetItem.providerPackage,
            label = widgetItem.label,
            defaultColSpan = widgetItem.colSpan,
            defaultRowSpan = widgetItem.rowSpan,
            minColSpan = widgetItem.minColSpan,
            minRowSpan = widgetItem.minRowSpan,
            resizableHorizontal = widgetItem.resizableHorizontal,
            resizableVertical = widgetItem.resizableVertical,
            hasConfigureActivity = true,
            configureOptional = false,
            description = "",
        )
        _hostEvents.tryEmit(LauncherHostEvent.LaunchWidgetConfigure(widgetItem.appWidgetId, descriptor))
    }

    private fun finalizeWidgetInsertion(appWidgetId: Int, descriptor: WidgetProviderDescriptor) {
        val targetPage = pendingWidgetTargetPageIndex.coerceAtLeast(0)
        val grid = uiState.value.gridConfig
        viewModelScope.launch {
            launcherRepository.mutateWorkspace { workspace ->
                WidgetLayoutEngine.addWidgetToPage(
                    workspace = workspace,
                    pageIndex = targetPage,
                    appWidgetId = appWidgetId,
                    descriptor = descriptor,
                    gridColumns = pendingWidgetGridColumns,
                    widgetSpacingDp = grid.widgetSpacingDp,
                )
            }
            overlayFlow.value = overlayFlow.value.copy(
                widgetPickerOpen = false,
                statusBanner = "Added Android widget \"${descriptor.label}\" to Page ${targetPage + 1}.",
            )
        }
    }

    fun openWidgetResize(pageIndex: Int, itemId: String) {
        overlayFlow.value = overlayFlow.value.copy(widgetResizeTarget = pageIndex to itemId)
    }

    fun closeWidgetResize() {
        overlayFlow.value = overlayFlow.value.copy(widgetResizeTarget = null)
    }

    fun resizeWidget(
        pageIndex: Int,
        itemId: String,
        newCols: Int,
        newRows: Int,
        gridColumns: Int = AdaptiveLauncherLayout.gridColumns(
            context.resources.configuration.screenWidthDp,
            uiState.value.gridConfig.gridColumns,
        ),
    ) {
        viewModelScope.launch {
            launcherRepository.mutateWorkspace { workspace ->
                WidgetLayoutEngine.resizeWidget(workspace, pageIndex, itemId, newCols, newRows, gridColumns)
            }
        }
    }

    fun toggleWidgetBackdrop(pageIndex: Int, itemId: String) {
        viewModelScope.launch {
            launcherRepository.mutateWorkspace { workspace ->
                WidgetLayoutEngine.toggleWidgetBackdrop(workspace, pageIndex, itemId)
            }
        }
    }

    fun removeWidget(pageIndex: Int, itemId: String) {
        viewModelScope.launch {
            var deletedId: Int? = null
            launcherRepository.mutateWorkspace { workspace ->
                val (nextWs, removedWidgetId) = WidgetLayoutEngine.removeWidget(workspace, pageIndex, itemId)
                deletedId = removedWidgetId
                nextWs
            }
            deletedId?.let { widgetHostManager.deleteAppWidgetId(it) }
            overlayFlow.value = overlayFlow.value.copy(widgetResizeTarget = null)
        }
    }

    fun setMotionPreset(wireId: String) {
        updateGridConfig { it.copy(motionPreset = wireId) }
    }

    fun setWidgetSpacing(spacingDp: Int) {
        val clamped = spacingDp.coerceIn(2, 20)
        updateGridConfig { it.copy(widgetSpacingDp = clamped) }
        viewModelScope.launch {
            launcherRepository.mutateWorkspace { ws ->
                ws.copy(
                    pages = ws.pages.map { page ->
                        page.copy(
                            items = page.items.map { item ->
                                if (item is org.lamina.android.core.model.LauncherSlotItem.WidgetItem) {
                                    item.copy(spacingDp = clamped)
                                } else {
                                    item
                                }
                            },
                        )
                    },
                )
            }
        }
    }

    fun setWindowBarAppearance(immersive: Boolean, lightStatusBarIcons: Boolean?) {
        updateGridConfig { it.copy(windowImmersiveMode = immersive, lightStatusBarIcons = lightStatusBarIcons) }
    }

    fun handleHomeButtonOrBackPress(): Boolean {
        val current = overlayFlow.value
        return when {
            current.widgetResizeTarget != null -> {
                closeWidgetResize()
                true
            }
            current.widgetPickerOpen -> {
                closeWidgetPicker()
                true
            }
            current.iconMappingKey != null -> {
                closeIconMapper()
                true
            }
            current.settingsOpen -> {
                closeSettingsSheet()
                true
            }
            current.openFolder != null -> {
                closeFolder()
                true
            }
            current.drawerOpen -> {
                closeDrawer()
                true
            }
            current.editMode -> {
                setEditMode(false)
                true
            }
            else -> {
                _hostEvents.tryEmit(LauncherHostEvent.JumpToFirstPage)
                false
            }
        }
    }

    fun triggerGesture(trigger: LauncherGestureTrigger) {
        when (LauncherStateEngine.resolveGestureAction(uiState.value.gesturePrefs, trigger)) {
            LauncherGestureAction.NONE -> Unit
            LauncherGestureAction.OPEN_APP_DRAWER -> openDrawer(focusSearch = false)
            LauncherGestureAction.FOCUS_DRAWER_SEARCH -> openDrawer(focusSearch = true)
            LauncherGestureAction.TOGGLE_EDIT_MODE -> setEditMode(!overlayFlow.value.editMode)
            LauncherGestureAction.OPEN_LAUNCHER_SETTINGS -> openSettingsSheet()
            LauncherGestureAction.OPEN_LAMINA_STUDIO -> _hostEvents.tryEmit(LauncherHostEvent.OpenLaminaStudio)
            LauncherGestureAction.JUMP_FIRST_PAGE -> _hostEvents.tryEmit(LauncherHostEvent.JumpToFirstPage)
            LauncherGestureAction.OPEN_WIDGET_PICKER -> openWidgetPicker(0)
            LauncherGestureAction.OPEN_CONTROL_CENTER -> _hostEvents.tryEmit(LauncherHostEvent.OpenControlCenter)
            LauncherGestureAction.OPEN_NOTIFICATIONS_COMPANION -> _hostEvents.tryEmit(LauncherHostEvent.OpenNotificationsCompanion)
            LauncherGestureAction.TOGGLE_IMMERSIVE_BARS ->
                updateGridConfig { it.copy(windowImmersiveMode = !it.windowImmersiveMode) }
        }
    }

    fun applyThemeToLauncher(
        packageId: String,
        selection: ThemeApplyComponentSelection = ThemeApplyComponentSelection(),
    ) {
        viewModelScope.launch {
            when (val res = themeApplicationEngine.applyThemeToLauncher(packageId, selection, uiState.value.apps)) {
                is ThemeApplicationResult.Applied -> {
                    val note = res.skippedNotes.firstOrNull()?.let { " · $it" }.orEmpty()
                    overlayFlow.value = overlayFlow.value.copy(
                        statusBanner = "Applied ${res.appliedComponents.size} component(s) from \"${res.themeName}\"$note",
                    )
                }
                is ThemeApplicationResult.NotFound -> {
                    overlayFlow.value = overlayFlow.value.copy(statusBanner = "Theme package \"${res.packageId}\" not found.")
                }
                is ThemeApplicationResult.NothingSelected -> {
                    overlayFlow.value = overlayFlow.value.copy(statusBanner = res.reason)
                }
            }
        }
    }

    fun restorePreviousThemeSnapshot() {
        viewModelScope.launch {
            val restored = themeApplicationEngine.restorePreviousSnapshot()
            overlayFlow.value = overlayFlow.value.copy(
                statusBanner = if (restored) {
                    "Restored previous Lamina Launcher visual snapshot."
                } else {
                    "No previous visual snapshot available to restore."
                },
            )
        }
    }

    fun resetLauncherThemeToDefaults() {
        viewModelScope.launch {
            themeApplicationEngine.resetToLauncherDefaults()
            overlayFlow.value = overlayFlow.value.copy(
                statusBanner = "Reset Lamina Launcher colors, grid, and icon overrides to defaults.",
            )
        }
    }

    fun setDarkModeOverride(mode: String) {
        viewModelScope.launch { preferences.setDarkModeOverride(mode) }
    }

    fun setAccentOverride(hexOrNull: String?) {
        viewModelScope.launch { themeApplicationEngine.setAccentOverride(hexOrNull) }
    }

    fun setDynamicSystemAccent(enabled: Boolean) {
        viewModelScope.launch { themeApplicationEngine.setDynamicSystemAccent(enabled) }
    }

    fun setReducedEffectsMode(enabled: Boolean) {
        viewModelScope.launch { themeApplicationEngine.setReducedEffectsMode(enabled) }
    }

    fun setAdaptiveIconBackground(enabled: Boolean, hex: String? = null) {
        viewModelScope.launch { themeApplicationEngine.setAdaptiveIconBackground(enabled, hex) }
    }
}

private data class PersistentBundle(
    val apps: List<LauncherAppInfo>,
    val workspace: LauncherWorkspaceState,
    val gridConfig: LauncherGridConfig,
    val gestures: LauncherGesturePreferences,
    val themes: List<InstalledTheme>,
)
