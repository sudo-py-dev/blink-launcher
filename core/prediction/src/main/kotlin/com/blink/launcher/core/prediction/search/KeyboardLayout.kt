package com.blink.launcher.core.prediction.search

/**
 * Maps text typed with the wrong keyboard layout active back by key position
 * (Israeli standard SI-1452 Hebrew layout ↔ US QWERTY): "'ישאדשפפ" ↔ "whatsapp".
 */
object KeyboardLayout {
    private const val LATIN = "qwertyuiopasdfghjkl;'zxcvbnm,./"
    private const val HEBREW = "/'קראטוןםפשדגכעיחלךף,זסבהנמצתץ."

    private val hebrewToLatin = HEBREW.indices.associate { HEBREW[it] to LATIN[it] }
    private val latinToHebrew = LATIN.indices.associate { LATIN[it] to HEBREW[it] }

    /** The other-layout reading of [query], or null when no character changes. */
    fun swap(query: String): String? {
        val lower = query.lowercase()
        val hasHebrew = lower.any { it in 'א'..'ת' }
        val table = if (hasHebrew) hebrewToLatin else latinToHebrew
        val swapped = buildString(lower.length) { for (ch in lower) append(table[ch] ?: ch) }
        return swapped.takeIf { it != lower }
    }
}
