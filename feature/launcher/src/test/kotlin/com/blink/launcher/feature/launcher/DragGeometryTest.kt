package com.blink.launcher.feature.launcher

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.blink.launcher.core.model.Cell
import com.blink.launcher.feature.launcher.common.cellAt
import com.blink.launcher.feature.launcher.common.insertionIndexAt
import com.blink.launcher.feature.launcher.common.stickyCellAt
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DragGeometryTest {
    private val bounds = Rect(100f, 200f, 500f, 800f)

    @Test fun gridMappingUsesRootCoordinatesAndMirrorsColumns() {
        val point = Offset(150f, 350f)
        assertEquals(Cell(2, 0, 1), bounds.cellAt(point, 4, 6, 2, rtl = false))
        assertEquals(Cell(2, 3, 1), bounds.cellAt(point, 4, 6, 2, rtl = true))
    }

    @Test fun rejectsOutsideAndInvalidGridBounds() {
        assertNull(bounds.cellAt(Offset(99f, 350f), 4, 6, 0, false))
        assertNull(bounds.cellAt(Offset(500f, 350f), 4, 6, 0, false))
        assertNull(Rect.Zero.cellAt(Offset.Zero, 4, 6, 0, false))
        assertNull(bounds.cellAt(bounds.center, 0, 6, 0, false))
    }

    @Test fun dockPositionsMirrorAndClampInEitherDirection() {
        assertEquals(0, bounds.insertionIndexAt(Offset(100f, 0f), 4, false))
        assertEquals(4, bounds.insertionIndexAt(Offset(100f, 0f), 4, true))
        assertEquals(4, bounds.insertionIndexAt(Offset(600f, 0f), 4, false))
        assertEquals(0, bounds.insertionIndexAt(Offset(600f, 0f), 4, true))
        assertEquals(0, bounds.insertionIndexAt(bounds.center, 0, false))
        assertEquals(0, Rect.Zero.insertionIndexAt(Offset.Zero, 4, false))
    }

    @Test fun stickyTargetResistsBoundaryJitterAndReleasesAfterDeliberateMovement() {
        val previous = Cell(0, 0, 0)
        assertEquals(previous, bounds.stickyCellAt(Offset(220f, 250f), 4, 6, 0, false, previous))
        assertEquals(Cell(0, 1, 0), bounds.stickyCellAt(Offset(230f, 250f), 4, 6, 0, false, previous))
        assertNull(bounds.stickyCellAt(Offset(99f, 250f), 4, 6, 0, false, previous))
        assertEquals(Cell(1, 1, 0), bounds.stickyCellAt(Offset(205f, 250f), 4, 6, 1, false, previous))
    }

    @Test fun stickyTargetReleasesVerticallyAndAcrossMultipleColumns() {
        val previous = Cell(0, 0, 0)
        assertEquals(previous, bounds.stickyCellAt(Offset(150f, 320f), 4, 6, 0, false, previous))
        assertEquals(Cell(0, 0, 1), bounds.stickyCellAt(Offset(150f, 330f), 4, 6, 0, false, previous))
        assertEquals(Cell(0, 3, 0), bounds.stickyCellAt(Offset(450f, 250f), 4, 6, 0, false, previous))
    }

    @Test fun stickyTargetMirrorsInRtl() {
        val previous = Cell(0, 0, 0)
        assertEquals(previous, bounds.stickyCellAt(Offset(380f, 250f), 4, 6, 0, true, previous))
        assertEquals(Cell(0, 1, 0), bounds.stickyCellAt(Offset(370f, 250f), 4, 6, 0, true, previous))
    }
}
