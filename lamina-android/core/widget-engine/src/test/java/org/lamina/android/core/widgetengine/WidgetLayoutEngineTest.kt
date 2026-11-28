package org.lamina.android.core.widgetengine

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.lamina.android.core.model.LauncherSlotItem
import org.lamina.android.core.model.LauncherWorkspaceState

class WidgetLayoutEngineTest {

    private val json = Json { ignoreUnknownKeys = true }

    private fun sampleDescriptor(
        resizableH: Boolean = true,
        resizableV: Boolean = true,
    ) = WidgetProviderDescriptor(
        providerPackage = "com.example.clock",
        providerClass = "com.example.clock.ClockWidgetProvider",
        appName = "Clock",
        label = "World Clock",
        defaultColSpan = 2,
        defaultRowSpan = 2,
        minColSpan = 1,
        minRowSpan = 1,
        resizableHorizontal = resizableH,
        resizableVertical = resizableV,
        hasConfigureActivity = false,
        configureOptional = true,
        description = "Dual timezone widget",
    )

    @Test
    fun `grid span computation maps dp metrics into bounded launcher cells`() {
        val (cols, rows) = WidgetLayoutEngine.computeGridSpan(
            minWidthDp = 250,
            minHeightDp = 120,
            gridColumns = 4,
        )
        assertTrue(cols in 3..4)
        assertEquals(2, rows)

        val (clampedCols, clampedRows) = WidgetLayoutEngine.computeGridSpan(
            minWidthDp = 900,
            minHeightDp = 900,
            gridColumns = 5,
        )
        assertEquals(5, clampedCols)
        assertEquals(4, clampedRows)

        val (tabletCols, _) = WidgetLayoutEngine.computeGridSpan(
            minWidthDp = 1200,
            minHeightDp = 200,
            gridColumns = 10,
        )
        assertEquals(10, tabletCols)
    }

    @Test
    fun `tablet widget span can use the expanded adaptive grid`() {
        val descriptor = sampleDescriptor().copy(defaultColSpan = 9, minColSpan = 2)
        val workspace = WidgetLayoutEngine.addWidgetToPage(
            workspace = LauncherWorkspaceState(),
            pageIndex = 0,
            appWidgetId = 99,
            descriptor = descriptor,
            gridColumns = 10,
        )
        val widget = workspace.pages.single().items.single() as LauncherSlotItem.WidgetItem
        assertEquals(9, widget.colSpan)
        assertEquals(10, widget.maxColSpan)
        assertEquals(9, WidgetLayoutEngine.clampWidgetSpan(widget, 9, 2, 10).first)
    }

    @Test
    fun `adding, resizing, toggling backdrop, and removing widget persist cleanly through JSON`() {
        var ws = LauncherWorkspaceState()
        ws = WidgetLayoutEngine.addWidgetToPage(
            workspace = ws,
            pageIndex = 1,
            appWidgetId = 42,
            descriptor = sampleDescriptor(resizableH = true, resizableV = false),
            gridColumns = 4,
            widgetSpacingDp = 10,
        )
        assertEquals(2, ws.pages.size)
        val widget = ws.pages[1].items.single() as LauncherSlotItem.WidgetItem
        assertEquals(42, widget.appWidgetId)
        assertEquals(10, widget.spacingDp)

        // Resize horizontally succeeds, vertical stays locked because resizableVertical=false
        ws = WidgetLayoutEngine.resizeWidget(ws, 1, widget.itemId, newColSpan = 4, newRowSpan = 4, gridColumns = 4)
        val resized = ws.pages[1].items.single() as LauncherSlotItem.WidgetItem
        assertEquals(4, resized.colSpan)
        assertEquals(2, resized.rowSpan)

        // Toggle glass backdrop
        ws = WidgetLayoutEngine.toggleWidgetBackdrop(ws, 1, widget.itemId)
        assertFalse((ws.pages[1].items.single() as LauncherSlotItem.WidgetItem).backgroundTintEnabled)

        // Persistence roundtrip
        val encoded = json.encodeToString(ws)
        val decoded = json.decodeFromString<LauncherWorkspaceState>(encoded)
        val restoredWidget = decoded.pages[1].items.single() as LauncherSlotItem.WidgetItem
        assertEquals(42, restoredWidget.appWidgetId)
        assertEquals(4, restoredWidget.colSpan)

        // Removal returns allocated appWidgetId for AppWidgetHost cleanup
        val (afterRemove, removedId) = WidgetLayoutEngine.removeWidget(decoded, 1, widget.itemId)
        assertEquals(42, removedId)
        assertTrue(afterRemove.pages[1].items.isEmpty())
    }

    @Test
    fun `availability partition identifies orphaned widgets without crashing or silently wiping layout`() {
        var ws = LauncherWorkspaceState()
        ws = WidgetLayoutEngine.addWidgetToPage(ws, 0, 101, sampleDescriptor(), gridColumns = 4)
        ws = WidgetLayoutEngine.addWidgetToPage(ws, 0, 102, sampleDescriptor(), gridColumns = 4)

        val report = WidgetLayoutEngine.partitionUnavailableWidgets(ws) { id -> id == 101 }
        assertEquals(setOf(101), report.healthyWidgetIds)
        assertEquals(setOf(102), report.unavailableWidgetIds)
        assertEquals(2, ws.pages[0].items.size)
    }
}
