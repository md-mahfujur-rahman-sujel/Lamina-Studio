package org.lamina.android.feature.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.lamina.android.core.model.LauncherConfig

class AdaptiveLauncherLayoutTest {
    @Test
    fun `window width maps to compact medium and expanded classes`() {
        assertEquals(LaminaWindowWidthClass.COMPACT, AdaptiveLauncherLayout.windowWidthClass(599))
        assertEquals(LaminaWindowWidthClass.MEDIUM, AdaptiveLauncherLayout.windowWidthClass(600))
        assertEquals(LaminaWindowWidthClass.MEDIUM, AdaptiveLauncherLayout.windowWidthClass(839))
        assertEquals(LaminaWindowWidthClass.EXPANDED, AdaptiveLauncherLayout.windowWidthClass(840))
    }

    @Test
    fun `adaptive grid keeps user choice on compact windows and provides tablet columns`() {
        assertEquals(4, AdaptiveLauncherLayout.gridColumns(390, 4))
        assertEquals(6, AdaptiveLauncherLayout.gridColumns(390, 8))
        assertEquals(6, AdaptiveLauncherLayout.gridColumns(720, 4))
        assertEquals(8, AdaptiveLauncherLayout.gridColumns(720, 8))
        assertEquals(8, AdaptiveLauncherLayout.gridColumns(1024, 4))
        assertEquals(10, AdaptiveLauncherLayout.gridColumns(1024, 10))
    }

    @Test
    fun `resolveAdaptiveSpec adapts columns and dock capacity for foldable postures and landscape`() {
        val config = LauncherConfig(
            gridColumns = 4,
            tabletGridColumns = 8,
            foldableGridColumns = 6,
            landscapeGridColumns = 6,
            tabletDockMaxItems = 7,
        )
        val bookSpec = AdaptiveLauncherLayout.resolveAdaptiveSpec(
            widthDp = 700,
            heightDp = 820,
            requestedColumns = 4,
            requestedDockMax = 4,
            launcherConfig = config,
            posture = LaminaFoldPosture.HALF_OPENED_BOOK,
        )
        assertEquals(LaminaFoldPosture.HALF_OPENED_BOOK, bookSpec.posture)
        assertEquals(6, bookSpec.gridColumns)
        assertEquals(7, bookSpec.dockMaxItems)

        val tabletLandscape = AdaptiveLauncherLayout.resolveAdaptiveSpec(
            widthDp = 1280,
            heightDp = 800,
            requestedColumns = 4,
            requestedDockMax = 4,
            launcherConfig = config,
            posture = LaminaFoldPosture.FLAT,
        )
        assertTrue(tabletLandscape.isLandscape)
        assertEquals(LaminaWindowWidthClass.EXPANDED, tabletLandscape.widthClass)
        assertEquals(8, tabletLandscape.gridColumns)
        assertEquals(7, tabletLandscape.dockMaxItems)
    }
}
