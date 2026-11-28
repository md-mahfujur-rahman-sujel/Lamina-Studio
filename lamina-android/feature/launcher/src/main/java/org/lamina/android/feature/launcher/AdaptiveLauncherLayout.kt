package org.lamina.android.feature.launcher

import org.lamina.android.core.model.LauncherConfig

/** Window classes use the current app window width in dp, so split-screen and resized windows adapt too. */
enum class LaminaWindowWidthClass {
    COMPACT,
    MEDIUM,
    EXPANDED,
}

enum class LaminaFoldPosture {
    FLAT,
    HALF_OPENED_BOOK,
    HALF_OPENED_TABLETOP,
}

data class AdaptiveLauncherSpec(
    val widthClass: LaminaWindowWidthClass,
    val isLandscape: Boolean,
    val posture: LaminaFoldPosture,
    val gridColumns: Int,
    val dockMaxItems: Int,
    val widgetMaxColumns: Int,
)

object AdaptiveLauncherLayout {
    fun windowWidthClass(widthDp: Int): LaminaWindowWidthClass = when {
        widthDp < 600 -> LaminaWindowWidthClass.COMPACT
        widthDp < 840 -> LaminaWindowWidthClass.MEDIUM
        else -> LaminaWindowWidthClass.EXPANDED
    }

    fun gridColumns(widthDp: Int, requestedColumns: Int): Int = when (windowWidthClass(widthDp)) {
        LaminaWindowWidthClass.COMPACT -> requestedColumns.coerceIn(4, 6)
        LaminaWindowWidthClass.MEDIUM -> requestedColumns.coerceIn(6, 8)
        LaminaWindowWidthClass.EXPANDED -> requestedColumns.coerceIn(8, 10)
    }

    fun resolveAdaptiveSpec(
        widthDp: Int,
        heightDp: Int,
        requestedColumns: Int,
        requestedDockMax: Int,
        launcherConfig: LauncherConfig? = null,
        posture: LaminaFoldPosture = LaminaFoldPosture.FLAT,
    ): AdaptiveLauncherSpec {
        val widthClass = windowWidthClass(widthDp)
        val isLandscape = widthDp > heightDp
        val preferred = when {
            posture != LaminaFoldPosture.FLAT && widthClass != LaminaWindowWidthClass.COMPACT ->
                maxOf(requestedColumns, launcherConfig?.foldableGridColumns ?: 6)
            widthClass == LaminaWindowWidthClass.EXPANDED ->
                maxOf(requestedColumns, launcherConfig?.tabletGridColumns ?: 8)
            widthClass == LaminaWindowWidthClass.MEDIUM ->
                maxOf(requestedColumns, launcherConfig?.tabletGridColumns ?: 6)
            isLandscape ->
                maxOf(requestedColumns, launcherConfig?.landscapeGridColumns ?: 6)
            else -> requestedColumns
        }
        val cols = gridColumns(widthDp, preferred)
        val dockMax = when (widthClass) {
            LaminaWindowWidthClass.COMPACT -> requestedDockMax.coerceIn(3, 5)
            LaminaWindowWidthClass.MEDIUM -> maxOf(requestedDockMax, launcherConfig?.tabletDockMaxItems ?: 6).coerceIn(4, 8)
            LaminaWindowWidthClass.EXPANDED -> maxOf(requestedDockMax, launcherConfig?.tabletDockMaxItems ?: 8).coerceIn(5, 8)
        }
        return AdaptiveLauncherSpec(
            widthClass = widthClass,
            isLandscape = isLandscape,
            posture = posture,
            gridColumns = cols,
            dockMaxItems = dockMax,
            widgetMaxColumns = cols,
        )
    }
}
