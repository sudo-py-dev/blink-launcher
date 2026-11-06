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

    @Test fun reflowFreeTargetMovesNothing() {
        assertEquals(emptyMap(), GridOccupancy.reflow(mapOf(1L to Cell(0, 0, 0)), Cell(0, 1, 0), 4, 5))
    }

    @Test fun reflowPushesRowTowardNearestHole() {
        // Row 0: A B C _ ; drop on B's cell -> B and C shift right.
        val others = mapOf(1L to Cell(0, 0, 0), 2L to Cell(0, 1, 0), 3L to Cell(0, 2, 0))
        val moved = GridOccupancy.reflow(others, Cell(0, 1, 0), 4, 5)!!
        assertEquals(mapOf(2L to Cell(0, 2, 0), 3L to Cell(0, 3, 0)), moved)
    }

    @Test fun reflowPullsBackIntoVacatedCell() {
        // _ B C D (dragged item came from cell 0); drop on C -> B, C slide left.
        val others = mapOf(2L to Cell(0, 1, 0), 3L to Cell(0, 2, 0), 4L to Cell(0, 3, 0), 5L to Cell(0, 0, 1), 6L to Cell(0, 1, 1))
        val moved = GridOccupancy.reflow(others, Cell(0, 2, 0), 4, 5)!!
        assertEquals(mapOf(2L to Cell(0, 0, 0), 3L to Cell(0, 1, 0)), moved)
    }

    @Test fun reflowSkipsWidgetsAndRefusesOnThem() {
        val others = mapOf(1L to Cell(0, 0, 0), 9L to Cell(0, 1, 0, 2, 2))
        assertEquals(mapOf(1L to Cell(0, 3, 0)), GridOccupancy.reflow(others, Cell(0, 0, 0), 4, 5))
        assertEquals(null, GridOccupancy.reflow(others, Cell(0, 1, 1), 4, 5))
    }

    @Test fun reflowFullPageFails() {
        val full = (0 until 4).flatMap { x -> (0 until 5).map { y -> Cell(0, x, y) } }.mapIndexed { i, c -> i.toLong() to c }.toMap()
        assertEquals(null, GridOccupancy.reflow(full, Cell(0, 0, 0), 4, 5))
    }

    @Test fun reflowWidgetScattersIcons() {
        val others = mapOf(1L to Cell(0, 0, 0), 2L to Cell(0, 1, 1))
        val moved = GridOccupancy.reflow(others, Cell(0, 0, 0, 2, 2), 4, 5)!!
        assertEquals(setOf(1L, 2L), moved.keys)
        moved.values.forEach { assertFalse(it.overlaps(Cell(0, 0, 0, 2, 2))) }
    }
}
