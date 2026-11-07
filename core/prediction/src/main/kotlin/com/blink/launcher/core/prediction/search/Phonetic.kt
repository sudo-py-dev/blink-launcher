package com.blink.launcher.core.prediction.search

/**
 * Hebrew → Latin phonetic matching: "ספוטיפיי" finds Spotify, "וואטסאפ" finds WhatsApp.
 * Both sides reduce to a consonant skeleton (vowels, silent letters and doubles dropped, sounds
 * folded into classes such as f/p/פ → P, v/w/ו → V), then the query skeleton must prefix the label's.
 */
object Phonetic {
    private val hebrew =
        mapOf(
            'ב' to "B",
            'ג' to "G",
            'ד' to "D",
            'ז' to "Z",
            'ח' to "K",
            'ט' to "T",
            'כ' to "K",
            'ל' to "L",
            'מ' to "M",
            'נ' to "N",
            'ס' to "S",
            'פ' to "P",
            'צ' to "TS",
            'ק' to "K",
            'ר' to "R",
            'ש' to "S",
            'ת' to "T",
        )
    private val latinDigraphs =
        listOf(
            "ph" to "P",
            "sh" to "S",
            "ch" to "K",
            "th" to "T",
            "ck" to "K",
            "tz" to "TS",
            "ts" to "TS",
        )
    private val latin =
        mapOf(
            'b' to "B",
            'c' to "K",
            'd' to "D",
            'f' to "P",
            'g' to "G",
            'j' to "G",
            'k' to "K",
            'l' to "L",
            'm' to "M",
            'n' to "N",
            'p' to "P",
            'q' to "K",
            'r' to "R",
            's' to "S",
            't' to "T",
            'v' to "V",
            'w' to "V",
            'x' to "KS",
            'z' to "Z",
        )

    fun hasHebrew(text: String): Boolean = text.any { it in 'א'..'ת' }

    /** Skeleton of a Hebrew query (already normalized: finals folded, niqqud stripped). */
    fun hebrewSkeleton(text: String): String {
        val out = StringBuilder()
        for ((i, ch) in text.withIndex()) {
            val sound =
                when (ch) {
                    // ו is a consonant at a word start or doubled (וו), otherwise a vowel (o/u).
                    'ו' -> if (i == 0 || text.getOrNull(i - 1) == ' ' || text.getOrNull(i + 1) == 'ו') "V" else ""

                    else -> hebrew[ch] ?: ""
                }
            appendCollapsed(out, sound)
        }
        return out.toString()
    }

    /** Skeleton of a Latin label; empty when the label has no Latin letters. */
    fun latinSkeleton(text: String): String {
        val lower = text.lowercase()
        val out = StringBuilder()
        var i = 0
        while (i < lower.length) {
            val digraph = latinDigraphs.firstOrNull { lower.startsWith(it.first, i) }
            if (digraph != null) {
                appendCollapsed(out, digraph.second)
                i += 2
                continue
            }
            // A soft c ("Face", "Cinema", "Bicycle") sounds like s.
            val soft = lower[i] == 'c' && lower.getOrNull(i + 1)?.let { it in "eiy" } == true
            appendCollapsed(out, if (soft) "S" else latin[lower[i]] ?: "")
            i++
        }
        return out.toString()
    }

    /**
     * For comparing whole names: folds sounds Hebrew spelling does not keep apart (ב is b or v,
     * ז and ס for an English z or s), so "קנבה" meets Canva and "מיוזיק" meets Music.
     */
    fun fold(skeleton: String): String {
        val out = StringBuilder()
        for (c in skeleton) {
            appendCollapsed(
                out,
                when (c) {
                    'V' -> "B"
                    'Z' -> "S"
                    else -> c.toString()
                },
            )
        }
        return out.toString()
    }

    /** Folded readings of a Latin name: "ch" can be k (Chrome) or tsh (Chat, Snapchat). */
    fun latinReadings(text: String): Set<String> {
        val lower = text.lowercase()
        return setOf(lower, lower.replace("ch", "tsh")).map { fold(latinSkeleton(it)) }.filter { it.isNotEmpty() }.toSet()
    }

    private fun appendCollapsed(
        out: StringBuilder,
        sound: String,
    ) {
        for (c in sound) if (out.isEmpty() || out.last() != c) out.append(c)
    }
}
