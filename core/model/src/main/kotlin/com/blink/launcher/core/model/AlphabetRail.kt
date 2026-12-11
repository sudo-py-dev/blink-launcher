package com.blink.launcher.core.model

import java.util.Locale

/** One letter on a fast-scroll rail; [section] is where it scrolls to. */
data class RailEntry(
    val letter: String,
    /** Index of the section to show: the letter's own, or the next one that has apps. */
    val section: Int,
    /** False when no app starts with this letter (drawn dimmed). */
    val hasApps: Boolean,
)

/**
 * The full alphabet for a fast-scroll rail, not just the letters that happen to have apps:
 * A–Z, then the 22 Hebrew letters (when there are Hebrew labels or the device speaks Hebrew),
 * then # and … when used. Letters without apps jump to the nearest following section.
 */
object AlphabetRail {
    private val latin = ('A'..'Z').map { ScriptIndex.Latin(it.toString()) }
    private val hebrew = "אבגדהוזחטיכלמנסעפצקרשת".map { ScriptIndex.Hebrew(it.toString()) }

    fun build(
        sections: List<ScriptIndex>,
        includeHebrew: Boolean = isHebrewLocale(),
    ): List<RailEntry> {
        if (sections.isEmpty()) return emptyList()
        val showHebrew = includeHebrew || sections.any { it is ScriptIndex.Hebrew }
        val alphabet =
            buildList {
                addAll(latin)
                if (showHebrew) addAll(hebrew)
                if (ScriptIndex.Digit in sections) add(ScriptIndex.Digit)
                if (ScriptIndex.Other in sections) add(ScriptIndex.Other)
            }
        return alphabet.map { letter ->
            val exact = sections.indexOf(letter)
            val target =
                when {
                    exact >= 0 -> exact
                    else -> sections.indexOfFirst { it > letter }.takeIf { it >= 0 } ?: sections.lastIndex
                }
            RailEntry(letter.letter, target, exact >= 0)
        }
    }

    private fun isHebrewLocale(): Boolean = Locale.getDefault().language in setOf("iw", "he")
}
