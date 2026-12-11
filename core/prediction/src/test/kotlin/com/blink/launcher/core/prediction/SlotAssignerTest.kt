package com.blink.launcher.core.prediction

import kotlin.test.Test
import kotlin.test.assertEquals

class SlotAssignerTest {
    private val base = mapOf("a" to 0.3, "b" to 0.25, "c" to 0.2, "d" to 0.15, "e" to 0.06, "f" to 0.04)

    @Test fun fillsEasiestSlotWithMostLikely() {
        assertEquals(listOf("a", "b", "c", "d", "e"), SlotAssigner().update(base))
    }

    @Test fun challengerNeedsThreeConsecutiveWins() {
        val s = SlotAssigner()
        s.update(base)
        val boosted = base + ("f" to 0.2)
        assertEquals("e", s.update(boosted)[4])
        assertEquals("e", s.update(boosted)[4])
        assertEquals("f", s.update(boosted)[4])
        assertEquals(1, s.changes)
    }

    @Test fun streakResetsWhenChallengerFalters() {
        val s = SlotAssigner()
        s.update(base)
        val boosted = base + ("f" to 0.2)
        s.update(boosted)
        s.update(boosted)
        s.update(base)
        assertEquals("e", s.update(boosted)[4])
    }

    @Test fun smallLeadIsNotEnough() {
        val s = SlotAssigner()
        s.update(base)
        repeat(5) { s.update(base + ("f" to 0.065)) }
        assertEquals("e", s.current()[4])
    }

    @Test fun pinnedSlotsNeverMoveAndExcludedNeverShow() {
        val slots = SlotAssigner().update(base, pinned = mapOf(0 to "f"), excluded = setOf("a"))
        assertEquals(listOf("f", "b", "c", "d", "e"), slots)
    }

    @Test fun uninstalledHolderIsReplaced() {
        val s = SlotAssigner()
        s.update(base)
        assertEquals("f", s.update(base - "c")[2])
    }
}
