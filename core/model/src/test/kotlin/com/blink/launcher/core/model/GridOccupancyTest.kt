package com.blink.launcher.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GridOccupancyTest {
    @Test fun firstFreeSkipsOccupiedAndWraps() {
        val occupied = listOf(Cell(0, 0, 0, 2, 1), Cell(0, 3, 0))
        assertEquals(Cell(0, 2, 0), GridOccupancy.firstFree(occupied, 1, 1, 4, 5))
        assertEquals(Cell(0, 0, 1, 2, 2), GridOccupancy.firstFree(occupied, 2, 2, 4, 5))
    }

    @Test fun fullPageSpillsToNext() {
        val full = (0 until 4).flatMap { x -> (0 until 5).map { y -> Cell(0, x, y) } }
        assertEquals(Cell(1, 0, 0), GridOccupancy.firstFree(full, 1, 1, 4, 5))
    }

    @Test fun overlapAndBounds() {
        assertTrue(Cell(0, 1, 1, 2, 2).overlaps(Cell(0, 2, 2)))
        assertFalse(Cell(0, 1, 1, 2, 2).overlaps(Cell(1, 2, 2)))
        assertFalse(GridOccupancy.isFree(Cell(0, 3, 0, 2, 1), emptyList(), 4, 5))
    }

    @Test fun keyRoundTrip() {
        val key = AppKey("com.a", "com.a.Main", 10)
        assertEquals(key, AppKey.unflatten(key.flatten()))
    }
}
