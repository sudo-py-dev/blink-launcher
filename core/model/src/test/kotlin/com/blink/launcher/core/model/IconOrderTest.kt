package com.blink.launcher.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class IconOrderTest {
    @Test fun movesExistingIconWithoutDuplicatingIt() {
        assertEquals(listOf("b", "c", "a"), IconOrder.place(listOf("a", "b", "c"), "a", 2))
        assertEquals(listOf("c", "a", "b"), IconOrder.place(listOf("a", "b", "c"), "c", 0))
    }

    @Test fun fullDockAcceptsReorderingButRejectsNewIcons() {
        val keys = listOf("a", "b")
        assertNull(IconOrder.place(keys, "c", 0, capacity = 2))
        assertEquals(listOf("b", "a"), IconOrder.place(keys, "a", 1, capacity = 2))
        assertEquals(listOf("a", "b"), keys)
    }

    @Test fun clampsPositionsAndSupportsAnEmptyDock() {
        assertEquals(listOf("a"), IconOrder.place(emptyList(), "a", Int.MAX_VALUE))
        assertEquals(listOf("b", "a"), IconOrder.place(listOf("a"), "b", -1))
        assertNull(IconOrder.place(emptyList(), "a", 0, capacity = 0))
    }
}
