package org.lamina.android.feature.launcher

import org.lamina.android.core.model.LauncherAppInfo
import org.lamina.android.core.model.LauncherDrawerSortOrder
import org.lamina.android.core.model.LauncherGestureAction
import org.lamina.android.core.model.LauncherGesturePreferences
import org.lamina.android.core.model.LauncherPageSpec
import org.lamina.android.core.model.LauncherSlotItem
import org.lamina.android.core.model.LauncherWorkspaceState
import java.util.UUID

enum class LauncherGestureTrigger {
    SWIPE_UP,
    SWIPE_DOWN,
    DOUBLE_TAP,
    LONG_PRESS_EMPTY,
}

/**
 * Pure, deterministic workspace state engine for Lamina Launcher.
 * Separated from Android framework & Compose UI so pages, dock, folders,
 * drag-and-drop, icon mappings, and sorting can be exhaustively unit-tested.
 */
object LauncherStateEngine {

    fun initializeFromDiscoveryIfNeeded(
        workspace: LauncherWorkspaceState,
        discoveredApps: List<LauncherAppInfo>,
        gridCapacityPerPage: Int = 20,
        dockSlotCount: Int = 4,
    ): LauncherWorkspaceState {
        if (workspace.initializedFromDiscovery || discoveredApps.isEmpty()) {
            return reconcileWithDiscoveredApps(workspace, discoveredApps)
        }

        val sorted = discoveredApps
            .filter { it.isAvailable && it.isEnabled }
            .sortedBy { it.label.lowercase() }

        val dockApps = sorted.take(dockSlotCount.coerceIn(1, 6)).map { app ->
            LauncherSlotItem.AppShortcut(
                itemId = "dock-${app.componentKey}",
                packageName = app.packageName,
                activityName = app.activityName,
                cachedLabel = app.label,
            )
        }
        val dockKeys = dockApps.map { it.componentKey }.toSet()
        val remaining = sorted.filterNot { it.componentKey in dockKeys }

        val pageCap = gridCapacityPerPage.coerceAtLeast(4)
        val initialPages = if (remaining.isEmpty()) {
            listOf(LauncherPageSpec(pageId = "page-0"))
        } else {
            remaining.chunked(pageCap).take(3).mapIndexed { index, chunk ->
                LauncherPageSpec(
                    pageId = "page-$index",
                    items = chunk.map { app ->
                        LauncherSlotItem.AppShortcut(
                            itemId = "app-${app.componentKey}-${UUID.randomUUID().toString().take(6)}",
                            packageName = app.packageName,
                            activityName = app.activityName,
                            cachedLabel = app.label,
                        )
                    },
                )
            }
        }

        return workspace.copy(
            pages = initialPages,
            dockItems = dockApps,
            initializedFromDiscovery = true,
        )
    }

    /**
     * Updates cached labels from fresh PackageManager metadata while keeping pinned layout slots intact.
     */
    fun reconcileWithDiscoveredApps(
        workspace: LauncherWorkspaceState,
        discoveredApps: List<LauncherAppInfo>,
    ): LauncherWorkspaceState {
        val appMap = discoveredApps.associateBy { it.componentKey }

        fun refreshShortcut(shortcut: LauncherSlotItem.AppShortcut): LauncherSlotItem.AppShortcut {
            val fresh = appMap[shortcut.componentKey]
            return if (fresh != null && fresh.label != shortcut.cachedLabel) {
                shortcut.copy(cachedLabel = fresh.label)
            } else {
                shortcut
            }
        }

        val updatedPages = workspace.pages.ifEmpty { listOf(LauncherPageSpec("page-0")) }.map { page ->
            page.copy(
                items = page.items.map { item ->
                    when (item) {
                        is LauncherSlotItem.AppShortcut -> refreshShortcut(item)
                        is LauncherSlotItem.Folder -> item.copy(apps = item.apps.map(::refreshShortcut))
                        is LauncherSlotItem.WidgetItem -> item
                    }
                },
            )
        }
        val updatedDock = workspace.dockItems.map(::refreshShortcut)
        return workspace.copy(pages = updatedPages, dockItems = updatedDock)
    }

    /**
     * Removes any home/dock/folder shortcuts pointing to packages that were uninstalled or permanently disabled.
     */
    fun pruneUnavailableApps(
        workspace: LauncherWorkspaceState,
        discoveredApps: List<LauncherAppInfo>,
    ): LauncherWorkspaceState {
        val availableKeys = discoveredApps
            .filter { it.isAvailable && it.isEnabled }
            .map { it.componentKey }
            .toSet()

        val updatedPages = workspace.pages.map { page ->
            val kept = page.items.mapNotNull { item ->
                when (item) {
                    is LauncherSlotItem.AppShortcut ->
                        item.takeIf { it.componentKey in availableKeys }
                    is LauncherSlotItem.Folder -> {
                        val remainingApps = item.apps.filter { it.componentKey in availableKeys }
                        if (remainingApps.isEmpty()) null else item.copy(apps = remainingApps)
                    }
                    is LauncherSlotItem.WidgetItem -> item
                }
            }
            page.copy(items = kept)
        }.ifEmpty { listOf(LauncherPageSpec("page-0")) }

        val updatedDock = workspace.dockItems.filter { it.componentKey in availableKeys }
        val updatedFavorites = workspace.favoriteComponentKeys.filter { it in availableKeys }
        return workspace.copy(
            pages = updatedPages,
            dockItems = updatedDock,
            favoriteComponentKeys = updatedFavorites,
        )
    }

    fun addAppToPage(
        workspace: LauncherWorkspaceState,
        app: LauncherAppInfo,
        pageIndex: Int = 0,
    ): LauncherWorkspaceState {
        val pages = ensurePageIndex(workspace.pages, pageIndex).toMutableList()
        val target = pages[pageIndex]
        val shortcut = LauncherSlotItem.AppShortcut(
            itemId = "app-${app.componentKey}-${UUID.randomUUID().toString().take(6)}",
            packageName = app.packageName,
            activityName = app.activityName,
            cachedLabel = app.label,
        )
        pages[pageIndex] = target.copy(items = target.items + shortcut)
        return workspace.copy(pages = pages, initializedFromDiscovery = true)
    }

    fun removeItemFromPage(
        workspace: LauncherWorkspaceState,
        pageIndex: Int,
        itemId: String,
    ): LauncherWorkspaceState {
        if (pageIndex !in workspace.pages.indices) return workspace
        val pages = workspace.pages.toMutableList()
        val page = pages[pageIndex]
        pages[pageIndex] = page.copy(items = page.items.filterNot { it.itemId == itemId })
        return workspace.copy(pages = pages)
    }

    fun moveItemWithinOrAcrossPages(
        workspace: LauncherWorkspaceState,
        sourcePageIndex: Int,
        itemId: String,
        targetPageIndex: Int,
        targetIndex: Int? = null,
    ): LauncherWorkspaceState {
        if (sourcePageIndex !in workspace.pages.indices) return workspace
        val pages = ensurePageIndex(workspace.pages, targetPageIndex).toMutableList()
        val sourcePage = pages[sourcePageIndex]
        val movingItem = sourcePage.items.firstOrNull { it.itemId == itemId } ?: return workspace

        if (sourcePageIndex == targetPageIndex) {
            val mutable = sourcePage.items.toMutableList()
            val oldIndex = mutable.indexOfFirst { it.itemId == itemId }
            if (oldIndex < 0) return workspace
            mutable.removeAt(oldIndex)
            val insertAt = (targetIndex ?: mutable.size).coerceIn(0, mutable.size)
            mutable.add(insertAt, movingItem)
            pages[sourcePageIndex] = sourcePage.copy(items = mutable)
        } else {
            pages[sourcePageIndex] = sourcePage.copy(items = sourcePage.items.filterNot { it.itemId == itemId })
            val destPage = pages[targetPageIndex]
            val mutableDest = destPage.items.toMutableList()
            val insertAt = (targetIndex ?: mutableDest.size).coerceIn(0, mutableDest.size)
            mutableDest.add(insertAt, movingItem)
            pages[targetPageIndex] = destPage.copy(items = mutableDest)
        }
        return workspace.copy(pages = pages)
    }

    fun movePageAppToDock(
        workspace: LauncherWorkspaceState,
        sourcePageIndex: Int,
        itemId: String,
        targetDockIndex: Int? = null,
        maxDockSlots: Int = 4,
    ): LauncherWorkspaceState {
        if (sourcePageIndex !in workspace.pages.indices) return workspace
        val sourcePage = workspace.pages[sourcePageIndex]
        val shortcut = sourcePage.items.firstOrNull { it.itemId == itemId } as? LauncherSlotItem.AppShortcut
            ?: return workspace

        val dock = workspace.dockItems.toMutableList()
        val pages = workspace.pages.toMutableList()

        // Remove from page first
        val newPageItems = sourcePage.items.toMutableList()
        val sourceIndex = newPageItems.indexOfFirst { it.itemId == itemId }
        newPageItems.removeAt(sourceIndex)

        val insertAt = (targetDockIndex ?: dock.size).coerceIn(0, dock.size)
        val cap = maxDockSlots.coerceIn(1, 6)
        if (dock.size >= cap && dock.isNotEmpty()) {
            val displacedIndex = insertAt.coerceIn(0, dock.lastIndex)
            val displaced = dock.removeAt(displacedIndex)
            newPageItems.add(sourceIndex.coerceIn(0, newPageItems.size), displaced)
        }
        dock.add(insertAt.coerceIn(0, dock.size), shortcut)
        pages[sourcePageIndex] = sourcePage.copy(items = newPageItems)

        return workspace.copy(pages = pages, dockItems = dock, initializedFromDiscovery = true)
    }

    fun addAppToDock(
        workspace: LauncherWorkspaceState,
        app: LauncherAppInfo,
        maxDockSlots: Int = 4,
    ): LauncherWorkspaceState {
        val cap = maxDockSlots.coerceIn(1, 6)
        val dock = workspace.dockItems.toMutableList()
        val existingIdx = dock.indexOfFirst { it.componentKey == app.componentKey }
        if (existingIdx >= 0) return workspace

        val shortcut = LauncherSlotItem.AppShortcut(
            itemId = "dock-${app.componentKey}-${UUID.randomUUID().toString().take(6)}",
            packageName = app.packageName,
            activityName = app.activityName,
            cachedLabel = app.label,
        )
        if (dock.size >= cap && dock.isNotEmpty()) {
            dock.removeAt(dock.lastIndex)
        }
        dock.add(shortcut)
        return workspace.copy(dockItems = dock, initializedFromDiscovery = true)
    }

    fun moveDockItemToPage(
        workspace: LauncherWorkspaceState,
        dockItemId: String,
        targetPageIndex: Int,
        targetIndex: Int? = null,
    ): LauncherWorkspaceState {
        val dockItem = workspace.dockItems.firstOrNull { it.itemId == dockItemId } ?: return workspace
        val updatedDock = workspace.dockItems.filterNot { it.itemId == dockItemId }
        val pages = ensurePageIndex(workspace.pages, targetPageIndex).toMutableList()
        val destPage = pages[targetPageIndex]
        val destList = destPage.items.toMutableList()
        val insertAt = (targetIndex ?: destList.size).coerceIn(0, destList.size)
        destList.add(insertAt, dockItem)
        pages[targetPageIndex] = destPage.copy(items = destList)
        return workspace.copy(pages = pages, dockItems = updatedDock)
    }

    fun reorderDockItem(
        workspace: LauncherWorkspaceState,
        dockItemId: String,
        targetIndex: Int,
    ): LauncherWorkspaceState {
        val dock = workspace.dockItems.toMutableList()
        val oldIndex = dock.indexOfFirst { it.itemId == dockItemId }
        if (oldIndex < 0) return workspace
        val item = dock.removeAt(oldIndex)
        dock.add(targetIndex.coerceIn(0, dock.size), item)
        return workspace.copy(dockItems = dock)
    }

    fun removeDockItem(
        workspace: LauncherWorkspaceState,
        dockItemId: String,
    ): LauncherWorkspaceState =
        workspace.copy(dockItems = workspace.dockItems.filterNot { it.itemId == dockItemId })

    /**
     * Merges a dragged shortcut onto an existing item on [targetPageIndex].
     * - If target is an AppShortcut: replaces target with a new Folder containing both apps.
     * - If target is an existing Folder: appends the dragged shortcut into that folder.
     */
    fun dropShortcutOntoItem(
        workspace: LauncherWorkspaceState,
        sourcePageIndex: Int?,
        sourceDockItemId: String?,
        draggedItemId: String,
        targetPageIndex: Int,
        targetItemId: String,
        defaultFolderTitle: String = "Folder",
    ): LauncherWorkspaceState {
        if (draggedItemId == targetItemId && sourcePageIndex == targetPageIndex) return workspace
        if (targetPageIndex !in workspace.pages.indices) return workspace

        var draggedShortcut: LauncherSlotItem.AppShortcut? = null
        var updatedWorkspace = workspace

        if (sourceDockItemId != null) {
            draggedShortcut = workspace.dockItems.firstOrNull { it.itemId == sourceDockItemId }
            if (draggedShortcut != null) {
                updatedWorkspace = updatedWorkspace.copy(
                    dockItems = updatedWorkspace.dockItems.filterNot { it.itemId == sourceDockItemId },
                )
            }
        } else if (sourcePageIndex != null && sourcePageIndex in workspace.pages.indices) {
            val srcPage = workspace.pages[sourcePageIndex]
            draggedShortcut = srcPage.items.firstOrNull { it.itemId == draggedItemId } as? LauncherSlotItem.AppShortcut
            if (draggedShortcut != null) {
                val pages = updatedWorkspace.pages.toMutableList()
                pages[sourcePageIndex] = srcPage.copy(items = srcPage.items.filterNot { it.itemId == draggedItemId })
                updatedWorkspace = updatedWorkspace.copy(pages = pages)
            }
        }

        if (draggedShortcut == null) return workspace

        val pages = updatedWorkspace.pages.toMutableList()
        val targetPage = pages[targetPageIndex]
        val targetIdx = targetPage.items.indexOfFirst { it.itemId == targetItemId }
        if (targetIdx < 0) return workspace

        val targetItem = targetPage.items[targetIdx]
        val newTargetItem: LauncherSlotItem = when (targetItem) {
            is LauncherSlotItem.AppShortcut -> LauncherSlotItem.Folder(
                itemId = "folder-${UUID.randomUUID().toString().take(8)}",
                title = defaultFolderTitle,
                apps = listOf(targetItem, draggedShortcut),
            )
            is LauncherSlotItem.Folder -> {
                if (targetItem.apps.any { it.itemId == draggedShortcut.itemId }) {
                    targetItem
                } else {
                    targetItem.copy(apps = targetItem.apps + draggedShortcut)
                }
            }
            is LauncherSlotItem.WidgetItem -> return workspace
        }

        val mutableTargetItems = targetPage.items.toMutableList()
        mutableTargetItems[targetIdx] = newTargetItem
        pages[targetPageIndex] = targetPage.copy(items = mutableTargetItems)
        return updatedWorkspace.copy(pages = pages)
    }

    fun createFolderFromShortcut(
        workspace: LauncherWorkspaceState,
        pageIndex: Int,
        itemId: String,
        folderTitle: String = "Folder",
    ): LauncherWorkspaceState {
        if (pageIndex !in workspace.pages.indices) return workspace
        val pages = workspace.pages.toMutableList()
        val page = pages[pageIndex]
        val idx = page.items.indexOfFirst { it.itemId == itemId }
        if (idx < 0) return workspace
        val shortcut = page.items[idx] as? LauncherSlotItem.AppShortcut ?: return workspace

        val folder = LauncherSlotItem.Folder(
            itemId = "folder-${UUID.randomUUID().toString().take(8)}",
            title = folderTitle.trim().ifBlank { "Folder" },
            apps = listOf(shortcut),
        )
        val mutable = page.items.toMutableList()
        mutable[idx] = folder
        pages[pageIndex] = page.copy(items = mutable)
        return workspace.copy(pages = pages)
    }

    fun addAppToFolder(
        workspace: LauncherWorkspaceState,
        pageIndex: Int,
        folderId: String,
        app: LauncherAppInfo,
    ): LauncherWorkspaceState {
        if (pageIndex !in workspace.pages.indices) return workspace
        val pages = workspace.pages.toMutableList()
        val page = pages[pageIndex]
        val idx = page.items.indexOfFirst { it.itemId == folderId }
        if (idx < 0) return workspace
        val folder = page.items[idx] as? LauncherSlotItem.Folder ?: return workspace

        val shortcut = LauncherSlotItem.AppShortcut(
            itemId = "app-${app.componentKey}-${UUID.randomUUID().toString().take(6)}",
            packageName = app.packageName,
            activityName = app.activityName,
            cachedLabel = app.label,
        )
        val mutable = page.items.toMutableList()
        mutable[idx] = folder.copy(apps = folder.apps + shortcut)
        pages[pageIndex] = page.copy(items = mutable)
        return workspace.copy(pages = pages)
    }

    fun renameFolder(
        workspace: LauncherWorkspaceState,
        pageIndex: Int,
        folderId: String,
        newTitle: String,
    ): LauncherWorkspaceState {
        if (pageIndex !in workspace.pages.indices) return workspace
        val cleaned = newTitle.trim().take(28).ifBlank { "Folder" }
        val pages = workspace.pages.toMutableList()
        val page = pages[pageIndex]
        pages[pageIndex] = page.copy(
            items = page.items.map { item ->
                if (item is LauncherSlotItem.Folder && item.itemId == folderId) {
                    item.copy(title = cleaned)
                } else {
                    item
                }
            },
        )
        return workspace.copy(pages = pages)
    }

    fun removeAppFromFolder(
        workspace: LauncherWorkspaceState,
        pageIndex: Int,
        folderId: String,
        appItemId: String,
        moveOutToPage: Boolean = false,
    ): LauncherWorkspaceState {
        if (pageIndex !in workspace.pages.indices) return workspace
        val pages = workspace.pages.toMutableList()
        val page = pages[pageIndex]
        val folderIdx = page.items.indexOfFirst { it.itemId == folderId }
        if (folderIdx < 0) return workspace
        val folder = page.items[folderIdx] as? LauncherSlotItem.Folder ?: return workspace
        val removedApp = folder.apps.firstOrNull { it.itemId == appItemId } ?: return workspace
        val remaining = folder.apps.filterNot { it.itemId == appItemId }

        val mutable = page.items.toMutableList()
        when {
            remaining.isEmpty() -> mutable.removeAt(folderIdx)
            else -> mutable[folderIdx] = folder.copy(apps = remaining)
        }
        if (moveOutToPage) {
            mutable.add(removedApp)
        }
        pages[pageIndex] = page.copy(items = mutable)
        return workspace.copy(pages = pages)
    }

    fun reorderAppInsideFolder(
        workspace: LauncherWorkspaceState,
        pageIndex: Int,
        folderId: String,
        appItemId: String,
        targetIndex: Int,
    ): LauncherWorkspaceState {
        if (pageIndex !in workspace.pages.indices) return workspace
        val pages = workspace.pages.toMutableList()
        val page = pages[pageIndex]
        val folderIdx = page.items.indexOfFirst { it.itemId == folderId }
        if (folderIdx < 0) return workspace
        val folder = page.items[folderIdx] as? LauncherSlotItem.Folder ?: return workspace
        val apps = folder.apps.toMutableList()
        val oldIdx = apps.indexOfFirst { it.itemId == appItemId }
        if (oldIdx < 0) return workspace
        val moving = apps.removeAt(oldIdx)
        apps.add(targetIndex.coerceIn(0, apps.size), moving)

        val mutable = page.items.toMutableList()
        mutable[folderIdx] = folder.copy(apps = apps)
        pages[pageIndex] = page.copy(items = mutable)
        return workspace.copy(pages = pages)
    }

    fun addPage(workspace: LauncherWorkspaceState): LauncherWorkspaceState {
        val nextId = "page-${UUID.randomUUID().toString().take(6)}"
        return workspace.copy(pages = workspace.pages + LauncherPageSpec(pageId = nextId))
    }

    fun removePageIfEmptyOrSafe(workspace: LauncherWorkspaceState, pageIndex: Int): LauncherWorkspaceState {
        if (workspace.pages.size <= 1 || pageIndex !in workspace.pages.indices) return workspace
        if (workspace.pages[pageIndex].items.isNotEmpty()) return workspace
        val mutable = workspace.pages.toMutableList()
        mutable.removeAt(pageIndex)
        return workspace.copy(pages = mutable)
    }

    fun setIconMapping(
        workspace: LauncherWorkspaceState,
        componentKey: String,
        relativeThemeIconAsset: String?,
    ): LauncherWorkspaceState {
        val nextMap = workspace.iconMappings.toMutableMap()
        if (relativeThemeIconAsset.isNullOrBlank()) {
            nextMap.remove(componentKey)
        } else {
            nextMap[componentKey] = relativeThemeIconAsset
        }
        return workspace.copy(iconMappings = nextMap)
    }

    fun toggleFavorite(
        workspace: LauncherWorkspaceState,
        componentKey: String,
    ): LauncherWorkspaceState {
        val favorites = workspace.favoriteComponentKeys.toMutableList()
        if (componentKey in favorites) {
            favorites.remove(componentKey)
        } else {
            favorites.add(componentKey)
        }
        return workspace.copy(favoriteComponentKeys = favorites)
    }

    fun recordAppLaunch(
        workspace: LauncherWorkspaceState,
        componentKey: String,
        epochMs: Long,
    ): LauncherWorkspaceState {
        val updatedRecent = workspace.recentLaunchEpochs.toMutableMap()
        updatedRecent[componentKey] = epochMs
        return workspace.copy(recentLaunchEpochs = updatedRecent)
    }

    fun filterAndSortDrawerApps(
        apps: List<LauncherAppInfo>,
        query: String,
        sortOrder: LauncherDrawerSortOrder,
        favoriteKeys: Set<String>,
        recentLaunchEpochs: Map<String, Long>,
        includeSystemApps: Boolean = true,
        categoryFilter: String = "All",
    ): List<LauncherAppInfo> {
        val cleanedQuery = query.trim()
        val filtered = apps.filter { app ->
            val matchesSystem = includeSystemApps || !app.isSystemApp
            val matchesCat = categoryFilter == "All" || app.category.equals(categoryFilter, ignoreCase = true)
            val matchesQuery = cleanedQuery.isEmpty() ||
                app.label.contains(cleanedQuery, ignoreCase = true) ||
                app.packageName.contains(cleanedQuery, ignoreCase = true)
            val matchesFav = sortOrder != LauncherDrawerSortOrder.FAVORITES || app.componentKey in favoriteKeys
            matchesSystem && matchesCat && matchesQuery && matchesFav
        }

        return when (sortOrder) {
            LauncherDrawerSortOrder.ALPHABETICAL ->
                filtered.sortedBy { it.label.lowercase() }
            LauncherDrawerSortOrder.RECENTLY_USED ->
                filtered.sortedWith(
                    compareByDescending<LauncherAppInfo> { recentLaunchEpochs[it.componentKey] ?: 0L }
                        .thenByDescending { it.lastUpdatedEpochMs }
                        .thenBy { it.label.lowercase() },
                )
            LauncherDrawerSortOrder.CATEGORY ->
                filtered.sortedWith(
                    compareBy<LauncherAppInfo> { it.category.lowercase() }
                        .thenBy { it.label.lowercase() },
                )
            LauncherDrawerSortOrder.FAVORITES ->
                filtered.sortedBy { it.label.lowercase() }
        }
    }

    fun resolveGestureAction(
        prefs: LauncherGesturePreferences,
        trigger: LauncherGestureTrigger,
    ): LauncherGestureAction = when (trigger) {
        LauncherGestureTrigger.SWIPE_UP -> prefs.resolveSwipeUp()
        LauncherGestureTrigger.SWIPE_DOWN -> prefs.resolveSwipeDown()
        LauncherGestureTrigger.DOUBLE_TAP -> prefs.resolveDoubleTap()
        LauncherGestureTrigger.LONG_PRESS_EMPTY -> prefs.resolveLongPressEmpty()
    }

    private fun ensurePageIndex(pages: List<LauncherPageSpec>, targetIndex: Int): List<LauncherPageSpec> {
        if (targetIndex < pages.size) return pages
        val mutable = pages.toMutableList()
        while (mutable.size <= targetIndex) {
            mutable.add(LauncherPageSpec(pageId = "page-${mutable.size}"))
        }
        return mutable
    }
}
