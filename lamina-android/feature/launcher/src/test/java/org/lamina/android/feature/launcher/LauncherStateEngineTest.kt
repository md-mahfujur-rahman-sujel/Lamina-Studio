package org.lamina.android.feature.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.lamina.android.core.model.LauncherAppInfo
import org.lamina.android.core.model.LauncherDrawerSortOrder
import org.lamina.android.core.model.LauncherGestureAction
import org.lamina.android.core.model.LauncherGesturePreferences
import org.lamina.android.core.model.LauncherSlotItem
import org.lamina.android.core.model.LauncherWorkspaceState

class LauncherStateEngineTest {

    private fun sampleApps(): List<LauncherAppInfo> = listOf(
        LauncherAppInfo("com.alpha.notes", "com.alpha.notes.MainActivity", "Notes", "Productivity", false, lastUpdatedEpochMs = 100L),
        LauncherAppInfo("com.beta.camera", "com.beta.camera.CamActivity", "Camera", "Photography", true, lastUpdatedEpochMs = 200L),
        LauncherAppInfo("com.gamma.music", "com.gamma.music.PlayerActivity", "Music", "Audio", false, lastUpdatedEpochMs = 300L),
        LauncherAppInfo("com.delta.maps", "com.delta.maps.MapsActivity", "Maps", "Maps", true, lastUpdatedEpochMs = 400L),
        LauncherAppInfo("com.epsilon.mail", "com.epsilon.mail.InboxActivity", "Mail", "Productivity", false, lastUpdatedEpochMs = 500L),
        LauncherAppInfo("com.zeta.arcade", "com.zeta.arcade.GameActivity", "Arcade", "Games", false, lastUpdatedEpochMs = 600L),
    )

    @Test
    fun `initializes dock and home pages from discovery without overwriting user customizations later`() {
        val apps = sampleApps()
        val seeded = LauncherStateEngine.initializeFromDiscoveryIfNeeded(
            workspace = LauncherWorkspaceState(),
            discoveredApps = apps,
            gridCapacityPerPage = 4,
            dockSlotCount = 3,
        )

        assertTrue(seeded.initializedFromDiscovery)
        assertEquals(3, seeded.dockItems.size)
        assertEquals(1, seeded.pages.size)
        assertEquals(3, seeded.pages[0].items.size)

        // Subsequent app update renames label in-place without resetting layout
        val renamedApps = apps.map {
            if (it.packageName == "com.alpha.notes") it.copy(label = "Notes Pro") else it
        }
        val reconciled = LauncherStateEngine.initializeFromDiscoveryIfNeeded(
            workspace = seeded,
            discoveredApps = renamedApps,
            gridCapacityPerPage = 4,
            dockSlotCount = 3,
        )
        val allShortcuts = reconciled.dockItems +
            reconciled.pages.flatMap { it.items.filterIsInstance<LauncherSlotItem.AppShortcut>() }
        assertTrue(allShortcuts.any { it.packageName == "com.alpha.notes" && it.cachedLabel == "Notes Pro" })
        assertEquals(3, reconciled.dockItems.size)
    }

    @Test
    fun `drag and drop reorders pages, swaps dock slots cleanly, and crosses pages`() {
        val apps = sampleApps()
        var ws = LauncherStateEngine.initializeFromDiscoveryIfNeeded(
            workspace = LauncherWorkspaceState(),
            discoveredApps = apps,
            gridCapacityPerPage = 4,
            dockSlotCount = 2,
        )
        ws = LauncherStateEngine.addPage(ws)
        assertEquals(2, ws.pages.size)

        val firstPageItem = ws.pages[0].items.first()
        val lastIndex = ws.pages[0].items.lastIndex
        ws = LauncherStateEngine.moveItemWithinOrAcrossPages(ws, 0, firstPageItem.itemId, 0, lastIndex)
        assertEquals(firstPageItem.itemId, ws.pages[0].items.last().itemId)

        // Move item to page 1
        ws = LauncherStateEngine.moveItemWithinOrAcrossPages(ws, 0, firstPageItem.itemId, 1, 0)
        assertTrue(ws.pages[1].items.any { it.itemId == firstPageItem.itemId })
        assertFalse(ws.pages[0].items.any { it.itemId == firstPageItem.itemId })

        // Non-empty page 1 cannot be accidentally deleted
        assertEquals(2, LauncherStateEngine.removePageIfEmptyOrSafe(ws, 1).pages.size)

        // Move page item to full dock of size 2 swaps displaced dock item back to page 1
        val origDockSize = ws.dockItems.size
        assertEquals(2, origDockSize)
        val prevDockFirst = ws.dockItems[0].itemId
        ws = LauncherStateEngine.movePageAppToDock(ws, 1, firstPageItem.itemId, targetDockIndex = 0, maxDockSlots = 2)
        assertEquals(2, ws.dockItems.size)
        assertEquals(firstPageItem.itemId, ws.dockItems[0].itemId)
        assertTrue(ws.pages[1].items.any { it.itemId == prevDockFirst })

        // Move dock item back to page 0
        ws = LauncherStateEngine.moveDockItemToPage(ws, firstPageItem.itemId, targetPageIndex = 0, targetIndex = 0)
        assertEquals(1, ws.dockItems.size)
        assertEquals(firstPageItem.itemId, ws.pages[0].items[0].itemId)
    }

    @Test
    fun `folder drop merge, rename, remove app, and unavailable pruning preserve state integrity`() {
        val apps = sampleApps()
        var ws = LauncherStateEngine.initializeFromDiscoveryIfNeeded(
            workspace = LauncherWorkspaceState(),
            discoveredApps = apps,
            gridCapacityPerPage = 8,
            dockSlotCount = 2,
        )
        val first = ws.pages[0].items[0] as LauncherSlotItem.AppShortcut
        val second = ws.pages[0].items[1] as LauncherSlotItem.AppShortcut
        val third = ws.pages[0].items[2] as LauncherSlotItem.AppShortcut

        // Drop first onto second -> creates folder with both
        ws = LauncherStateEngine.dropShortcutOntoItem(
            workspace = ws,
            sourcePageIndex = 0,
            sourceDockItemId = null,
            draggedItemId = first.itemId,
            targetPageIndex = 0,
            targetItemId = second.itemId,
        )
        val createdFolder = ws.pages[0].items.filterIsInstance<LauncherSlotItem.Folder>().single()
        assertEquals(2, createdFolder.apps.size)

        // Drop third into existing folder -> folder now has 3 apps
        ws = LauncherStateEngine.dropShortcutOntoItem(
            workspace = ws,
            sourcePageIndex = 0,
            sourceDockItemId = null,
            draggedItemId = third.itemId,
            targetPageIndex = 0,
            targetItemId = createdFolder.itemId,
        )
        ws = LauncherStateEngine.renameFolder(ws, 0, createdFolder.itemId, "Daily Essentials")
        val updatedFolder = ws.pages[0].items.first { it.itemId == createdFolder.itemId } as LauncherSlotItem.Folder
        assertEquals("Daily Essentials", updatedFolder.title)
        assertEquals(3, updatedFolder.apps.size)

        // Remove one app back onto home page
        ws = LauncherStateEngine.removeAppFromFolder(ws, 0, createdFolder.itemId, third.itemId, moveOutToPage = true)
        assertTrue(ws.pages[0].items.any { it.itemId == third.itemId })
        val afterRemove = ws.pages[0].items.first { it.itemId == createdFolder.itemId } as LauncherSlotItem.Folder
        assertEquals(2, afterRemove.apps.size)

        // Simulate uninstalling all remaining folder apps + verify prune removes empty folder cleanly
        val remainingDiscovered = apps.filterNot {
            it.componentKey == first.componentKey || it.componentKey == second.componentKey
        }
        ws = LauncherStateEngine.pruneUnavailableApps(ws, remainingDiscovered)
        assertTrue(ws.pages[0].items.none { it.itemId == createdFolder.itemId })
    }

    @Test
    fun `drawer search, sorting, favorites, icon mapping, and gesture resolution work deterministically`() {
        val apps = sampleApps()
        var ws = LauncherWorkspaceState()
        val notesKey = apps[0].componentKey
        val musicKey = apps[2].componentKey

        ws = LauncherStateEngine.toggleFavorite(ws, musicKey)
        ws = LauncherStateEngine.recordAppLaunch(ws, notesKey, epochMs = 9_999L)
        ws = LauncherStateEngine.setIconMapping(ws, notesKey, "assets/icons/notes.svg")

        assertEquals("assets/icons/notes.svg", ws.iconMappings[notesKey])
        ws = LauncherStateEngine.setIconMapping(ws, notesKey, null)
        assertNull(ws.iconMappings[notesKey])

        val byRecent = LauncherStateEngine.filterAndSortDrawerApps(
            apps = apps,
            query = "",
            sortOrder = LauncherDrawerSortOrder.RECENTLY_USED,
            favoriteKeys = ws.favoriteComponentKeys.toSet(),
            recentLaunchEpochs = ws.recentLaunchEpochs,
        )
        assertEquals(notesKey, byRecent.first().componentKey)

        val userAppsOnly = LauncherStateEngine.filterAndSortDrawerApps(
            apps = apps,
            query = "",
            sortOrder = LauncherDrawerSortOrder.ALPHABETICAL,
            favoriteKeys = ws.favoriteComponentKeys.toSet(),
            recentLaunchEpochs = ws.recentLaunchEpochs,
            includeSystemApps = false,
        )
        assertTrue(userAppsOnly.none { it.isSystemApp })

        val favOnly = LauncherStateEngine.filterAndSortDrawerApps(
            apps = apps,
            query = "mus",
            sortOrder = LauncherDrawerSortOrder.FAVORITES,
            favoriteKeys = ws.favoriteComponentKeys.toSet(),
            recentLaunchEpochs = ws.recentLaunchEpochs,
        )
        assertEquals(listOf(musicKey), favOnly.map { it.componentKey })

        val gestures = LauncherGesturePreferences(
            swipeUpAction = LauncherGestureAction.OPEN_APP_DRAWER.name,
            swipeDownAction = LauncherGestureAction.FOCUS_DRAWER_SEARCH.name,
            doubleTapAction = LauncherGestureAction.JUMP_FIRST_PAGE.name,
            longPressEmptyAction = LauncherGestureAction.OPEN_LAMINA_STUDIO.name,
        )
        assertEquals(LauncherGestureAction.OPEN_APP_DRAWER, LauncherStateEngine.resolveGestureAction(gestures, LauncherGestureTrigger.SWIPE_UP))
        assertEquals(LauncherGestureAction.FOCUS_DRAWER_SEARCH, LauncherStateEngine.resolveGestureAction(gestures, LauncherGestureTrigger.SWIPE_DOWN))
        assertEquals(LauncherGestureAction.JUMP_FIRST_PAGE, LauncherStateEngine.resolveGestureAction(gestures, LauncherGestureTrigger.DOUBLE_TAP))
        assertEquals(LauncherGestureAction.OPEN_LAMINA_STUDIO, LauncherStateEngine.resolveGestureAction(gestures, LauncherGestureTrigger.LONG_PRESS_EMPTY))

        val extendedGestures = LauncherGesturePreferences(
            swipeUpAction = LauncherGestureAction.OPEN_CONTROL_CENTER.name,
            swipeDownAction = LauncherGestureAction.OPEN_NOTIFICATIONS_COMPANION.name,
            doubleTapAction = LauncherGestureAction.TOGGLE_IMMERSIVE_BARS.name,
            longPressEmptyAction = LauncherGestureAction.OPEN_WIDGET_PICKER.name,
        )
        assertEquals(LauncherGestureAction.OPEN_CONTROL_CENTER, LauncherStateEngine.resolveGestureAction(extendedGestures, LauncherGestureTrigger.SWIPE_UP))
        assertEquals(LauncherGestureAction.OPEN_NOTIFICATIONS_COMPANION, LauncherStateEngine.resolveGestureAction(extendedGestures, LauncherGestureTrigger.SWIPE_DOWN))
        assertEquals(LauncherGestureAction.TOGGLE_IMMERSIVE_BARS, LauncherStateEngine.resolveGestureAction(extendedGestures, LauncherGestureTrigger.DOUBLE_TAP))
        assertEquals(LauncherGestureAction.OPEN_WIDGET_PICKER, LauncherStateEngine.resolveGestureAction(extendedGestures, LauncherGestureTrigger.LONG_PRESS_EMPTY))
    }

    @Test
    fun `reconcile and prune preserve bound Android widget items cleanly`() {
        val apps = sampleApps()
        val widget = LauncherSlotItem.WidgetItem(
            itemId = "widget-42",
            appWidgetId = 42,
            providerPackage = "com.example.clock",
            providerClass = "com.example.clock.ClockWidgetProvider",
            label = "Clock",
            colSpan = 2,
            rowSpan = 2,
        )
        val ws = LauncherWorkspaceState(
            pages = listOf(
                org.lamina.android.core.model.LauncherPageSpec(
                    pageId = "page-0",
                    items = listOf(widget),
                ),
            ),
            initializedFromDiscovery = true,
        )
        val reconciled = LauncherStateEngine.reconcileWithDiscoveredApps(ws, apps)
        val pruned = LauncherStateEngine.pruneUnavailableApps(reconciled, apps)
        assertEquals(1, pruned.pages[0].items.size)
        assertTrue(pruned.pages[0].items[0] is LauncherSlotItem.WidgetItem)
    }
}
