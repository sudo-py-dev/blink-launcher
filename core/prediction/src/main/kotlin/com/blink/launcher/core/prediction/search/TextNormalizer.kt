package com.blink.launcher.core.prediction.search

import java.text.Normalizer

/**
 * Folds text for matching: lowercase, Latin diacritics and Hebrew niqqud removed,
 * Hebrew final letters mapped to their regular form (ך→כ, ם→מ, ן→נ, ף→פ, ץ→צ).
 */
object TextNormalizer {
    private val combiningMarks = Regex("\\p{Mn}+")
    private val finalLetters = mapOf('ך' to 'כ', 'ם' to 'מ', 'ן' to 'נ', 'ף' to 'פ', 'ץ' to 'צ')

    fun normalize(text: String): String {
        val decomposed = Normalizer.normalize(text, Normalizer.Form.NFD)
        val stripped = combiningMarks.replace(decomposed, "")
        return buildString(stripped.length) {
            for (ch in stripped) append(finalLetters[ch] ?: ch.lowercaseChar())
        }
    }

    /**
     * Hebrew is written with or without the vowel letters י and ו: speech gives "אישתי" for a
     * contact saved as "אשתי", or "וואטסאפ" for "ווטסאפ". Inside a word (not its first or last
     * letter) they are dropped so both spellings fold together. Other scripts are unchanged.
     */
    fun spelling(word: String): String {
        val w = normalize(word)
        if (w.length < 3 || w.none { it in '\u05D0'..'\u05EA' }) return w
        return buildString(w.length) {
            w.forEachIndexed { i, c -> if (i == 0 || i == w.lastIndex || (c != 'י' && c != 'ו')) append(c) }
        }
    }

    /** [words] with each word reduced by [spelling], joined by spaces. */
    fun spellingKey(text: String): String = words(text).joinToString(" ", transform = ::spelling)

    /** Words of a normalized label, split on anything that is not a letter or digit, plus camelCase humps. */
    fun words(label: String): List<String> {
        val humped = label.replace(Regex("(?<=\\p{Ll})(?=\\p{Lu})"), " ")
        return normalize(humped).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
    }
}
