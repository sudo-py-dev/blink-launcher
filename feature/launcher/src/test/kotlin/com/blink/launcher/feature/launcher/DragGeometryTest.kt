package com.blink.launcher.feature.launcher

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.blink.launcher.core.model.Cell
import com.blink.launcher.feature.launcher.common.cellAt
import com.blink.launcher.feature.launcher.common.insertionIndexAt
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
}
