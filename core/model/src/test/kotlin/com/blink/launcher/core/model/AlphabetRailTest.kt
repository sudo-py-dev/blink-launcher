package com.blink.launcher.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AlphabetRailTest {
    private val sections = listOf(ScriptIndex.Latin("C"), ScriptIndex.Latin("M"), ScriptIndex.Hebrew("ו"), ScriptIndex.Hebrew("מ"))

    @Test fun showsEveryLetterOfBothAlphabets() {
        val rail = AlphabetRail.build(sections, includeHebrew = false)
        assertEquals(26 + 22, rail.size)
        assertEquals("A", rail.first().letter)
        assertEquals("ת", rail.last().letter)
    }

    @Test fun emptyLettersJumpToTheNextSection() {
        val rail = AlphabetRail.build(sections, includeHebrew = false).associateBy { it.letter }
        assertEquals(0, rail.getValue("A").section)
        assertFalse(rail.getValue("A").hasApps)
        assertEquals(1, rail.getValue("D").section)
        assertTrue(rail.getValue("M").hasApps)
        assertEquals(2, rail.getValue("Z").section)
        assertEquals(3, rail.getValue("ל").section)
        assertEquals(3, rail.getValue("ת").section)
    }

    @Test fun hebrewOnlyWhenNeeded() {
        val latinOnly = listOf(ScriptIndex.Latin("A"))
        assertEquals(26, AlphabetRail.build(latinOnly, includeHebrew = false).size)
        assertEquals(48, AlphabetRail.build(latinOnly, includeHebrew = true).size)
        assertEquals(27, AlphabetRail.build(latinOnly + ScriptIndex.Digit, includeHebrew = false).size)
    }
}
