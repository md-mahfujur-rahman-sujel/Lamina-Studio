package org.lamina.android.core.widgetengine

import org.lamina.android.core.model.LauncherPageSpec
import org.lamina.android.core.model.LauncherSlotItem
import org.lamina.android.core.model.LauncherWorkspaceState
import java.util.UUID
import kotlin.math.ceil

/**
 * Pure, JVM-testable widget layout, span math, resize clamping, and availability partitioning engine.
 */
object WidgetLayoutEngine {

    fun computeGridSpan(
        minWidthDp: Int,
        minHeightDp: Int,
        cellWidthDp: Int = 72,
        cellHeightDp: Int = 86,
        gridColumns: Int = 4,
    ): Pair<Int, Int> {
        val safeCellW = cellWidthDp.coerceAtLeast(48)
        val safeCellH = cellHeightDp.coerceAtLeast(56)
        val cols = ceil((minWidthDp.coerceAtLeast(40) + 12) / safeCellW.toDouble()).toInt()
            .coerceIn(1, gridColumns.coerceIn(4, 10))
        val rows = ceil((minHeightDp.coerceAtLeast(40) + 12) / safeCellH.toDouble()).toInt()
            .coerceIn(1, 4)
        return cols to rows
    }

    fun clampWidgetSpan(
        widget: LauncherSlotItem.WidgetItem,
        requestedCols: Int,
        requestedRows: Int,
        gridColumns: Int,
    ): Pair<Int, Int> {
        val maxColsAllowed = widget.maxColSpan.coerceIn(1, gridColumns.coerceIn(4, 10))
        val minColsAllowed = widget.minColSpan.coerceIn(1, maxColsAllowed)
        val maxRowsAllowed = widget.maxRowSpan.coerceIn(1, 5)
        val minRowsAllowed = widget.minRowSpan.coerceIn(1, maxRowsAllowed)

        val nextCols = if (widget.resizableHorizontal) {
            requestedCols.coerceIn(minColsAllowed, maxColsAllowed)
        } else {
            widget.colSpan.coerceIn(minColsAllowed, maxColsAllowed)
        }
        val nextRows = if (widget.resizableVertical) {
            requestedRows.coerceIn(minRowsAllowed, maxRowsAllowed)
        } else {
            widget.rowSpan.coerceIn(minRowsAllowed, maxRowsAllowed)
        }
        return nextCols to nextRows
    }

    fun addWidgetToPage(
        workspace: LauncherWorkspaceState,
        pageIndex: Int,
        appWidgetId: Int,
        descriptor: WidgetProviderDescriptor,
        gridColumns: Int,
        widgetSpacingDp: Int = 8,
    ): LauncherWorkspaceState {
        val pages = ensurePageIndex(workspace.pages, pageIndex).toMutableList()
        val page = pages[pageIndex]
        val clampedCol = descriptor.defaultColSpan.coerceIn(1, gridColumns.coerceIn(4, 10))
        val clampedRow = descriptor.defaultRowSpan.coerceIn(1, 4)

        val widget = LauncherSlotItem.WidgetItem(
            itemId = "widget-$appWidgetId-${UUID.randomUUID().toString().take(6)}",
            appWidgetId = appWidgetId,
            providerPackage = descriptor.providerPackage,
            providerClass = descriptor.providerClass,
            label = descriptor.label,
            colSpan = clampedCol,
            rowSpan = clampedRow,
            minColSpan = descriptor.minColSpan.coerceIn(1, gridColumns),
            minRowSpan = descriptor.minRowSpan.coerceIn(1, 4),
            maxColSpan = gridColumns.coerceIn(4, 10),
            maxRowSpan = 4,
            resizableHorizontal = descriptor.resizableHorizontal,
            resizableVertical = descriptor.resizableVertical,
            backgroundTintEnabled = true,
            spacingDp = widgetSpacingDp.coerceIn(2, 20),
        )
        pages[pageIndex] = page.copy(items = page.items + widget)
        return workspace.copy(pages = pages, initializedFromDiscovery = true)
    }

    fun resizeWidget(
        workspace: LauncherWorkspaceState,
        pageIndex: Int,
        itemId: String,
        newColSpan: Int,
        newRowSpan: Int,
        gridColumns: Int,
    ): LauncherWorkspaceState {
        if (pageIndex !in workspace.pages.indices) return workspace
        val pages = workspace.pages.toMutableList()
        val page = pages[pageIndex]
        pages[pageIndex] = page.copy(
            items = page.items.map { item ->
                if (item is LauncherSlotItem.WidgetItem && item.itemId == itemId) {
                    val (cols, rows) = clampWidgetSpan(item, newColSpan, newRowSpan, gridColumns)
                    item.copy(colSpan = cols, rowSpan = rows)
                } else {
                    item
                }
            },
        )
        return workspace.copy(pages = pages)
    }

    fun toggleWidgetBackdrop(
        workspace: LauncherWorkspaceState,
        pageIndex: Int,
        itemId: String,
    ): LauncherWorkspaceState {
        if (pageIndex !in workspace.pages.indices) return workspace
        val pages = workspace.pages.toMutableList()
        val page = pages[pageIndex]
        pages[pageIndex] = page.copy(
            items = page.items.map { item ->
                if (item is LauncherSlotItem.WidgetItem && item.itemId == itemId) {
                    item.copy(backgroundTintEnabled = !item.backgroundTintEnabled)
                } else {
                    item
                }
            },
        )
        return workspace.copy(pages = pages)
    }

    fun removeWidget(
        workspace: LauncherWorkspaceState,
        pageIndex: Int,
        itemId: String,
    ): Pair<LauncherWorkspaceState, Int?> {
        if (pageIndex !in workspace.pages.indices) return workspace to null
        val page = workspace.pages[pageIndex]
        val removed = page.items.firstOrNull { it.itemId == itemId } as? LauncherSlotItem.WidgetItem
            ?: return workspace to null
        val pages = workspace.pages.toMutableList()
        pages[pageIndex] = page.copy(items = page.items.filterNot { it.itemId == itemId })
        return workspace.copy(pages = pages) to removed.appWidgetId
    }

    fun partitionUnavailableWidgets(
        workspace: LauncherWorkspaceState,
        isWidgetIdAvailable: (Int) -> Boolean,
    ): WidgetAvailabilityReport {
        val allWidgets = workspace.pages.flatMap { it.items.filterIsInstance<LauncherSlotItem.WidgetItem>() }
        val healthy = allWidgets.filter { isWidgetIdAvailable(it.appWidgetId) }.map { it.appWidgetId }.toSet()
        val unavailable = allWidgets.filterNot { it.appWidgetId in healthy }.map { it.appWidgetId }.toSet()
        return WidgetAvailabilityReport(healthyWidgetIds = healthy, unavailableWidgetIds = unavailable)
    }

    private fun ensurePageIndex(pages: List<LauncherPageSpec>, targetIndex: Int): List<LauncherPageSpec> {
        if (targetIndex < pages.size) return pages
        val mutable = pages.toMutableList()
        while (mutable.size <= targetIndex) {
            mutable.add(LauncherPageSpec(pageId = "page-${mutable.size}"))
        }
        return mutable
    }

    data class WidgetAvailabilityReport(
        val healthyWidgetIds: Set<Int>,
        val unavailableWidgetIds: Set<Int>,
    )
}
