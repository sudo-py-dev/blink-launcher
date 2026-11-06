package com.blink.launcher.core.prediction.search

/** One searchable thing (app, later shortcut/contact/setting), indexed once when the set changes. */
class SearchItem<T>(
    val value: T,
    val id: String,
    label: String,
) {
    internal val normalized = TextNormalizer.normalize(label)
    internal val words = TextNormalizer.words(label)
    internal val initials = words.joinToString("") { it.take(1) }
    internal val phonetic = Phonetic.latinSkeleton(normalized)
}

/**
 * Ranks items for a query, in tiers: learned choice > label prefix > word prefix > initials >
 * substring > Hebrew phonetic match on a Latin label > one typo (queries of 4+ chars). The wrong-keyboard-layout reading of the query is
 * tried with the same tiers, one step lower. Ties break by [prior] (the prediction score).
 *
 * Pure function of its inputs: no allocation beyond the result list for a typical query.
 */
class SearchMatcher<T>(
    private val items: List<SearchItem<T>>,
) {
    fun search(
        rawQuery: String,
        learned: Map<String, Int> = emptyMap(),
        prior: (T) -> Double = { 0.0 },
        limit: Int = 50,
    ): List<T> {
        val trimmed = rawQuery.trim()
        val query = TextNormalizer.normalize(trimmed)
        if (query.isEmpty() || limit <= 0) return emptyList()
        // Swap before folding: final and regular Hebrew letters sit on different keys.
        val swapped = KeyboardLayout.swap(trimmed)?.let(TextNormalizer::normalize)
        val phonetic = if (Phonetic.hasHebrew(query)) Phonetic.hebrewSkeleton(query).takeIf { it.length >= 2 } else null

        val scored = ArrayList<Pair<SearchItem<T>, Int>>()
        for (item in items) {
            var tier = tierOf(item, query)
            if (swapped != null) tier = maxOf(tier, tierOf(item, swapped) - 1)
            if (phonetic != null && tier < PHONETIC && item.phonetic.startsWith(phonetic)) tier = PHONETIC
            if (tier <= 0) continue
            val learnedCount = learned[item.id] ?: 0
            if (learnedCount > 0 && tier < EXACT) tier = LEARNED + minOf(learnedCount, MAX_LEARNED_BONUS)
            scored += item to tier
        }
        return scored
            .sortedWith(
                compareByDescending<Pair<SearchItem<T>, Int>> { it.second }.thenByDescending { prior(it.first.value) },
            ).distinctBy { it.first.id }
            .take(limit)
            .map { it.first.value }
    }

    private fun tierOf(
        item: SearchItem<T>,
        q: String,
    ): Int =
        when {
            item.normalized == q -> EXACT
            item.normalized.startsWith(q) -> PREFIX
            item.words.any { it.startsWith(q) } -> WORD_PREFIX
            q.length >= 2 && item.initials.startsWith(q) -> INITIALS
            q.length >= 2 && item.normalized.contains(q) -> SUBSTRING
            q.length >= 4 && withinOneEdit(item, q) -> TYPO
            else -> 0
        }

    private fun withinOneEdit(
        item: SearchItem<T>,
        q: String,
    ): Boolean = item.words.any { word -> prefixWithinOneEdit(word, q) } || prefixWithinOneEdit(item.normalized, q)

    private companion object {
        const val TYPO = 2
        const val PHONETIC = 3
        const val SUBSTRING = 4
        const val INITIALS = 6
        const val WORD_PREFIX = 8
        const val PREFIX = 10
        const val EXACT = 30
        const val LEARNED = 20
        const val MAX_LEARNED_BONUS = 5
    }
}

/** True if some prefix of [text] is within one insertion, deletion or substitution of [q]. */
internal fun prefixWithinOneEdit(
    text: String,
    q: String,
): Boolean {
    var i = 0
    while (i < q.length && i < text.length && text[i] == q[i]) i++
    if (i == q.length) return true
    if (i == text.length) return q.length - i == 1

    fun rest(
        t: Int,
        s: Int,
    ): Boolean = text.regionMatches(t, q, s, q.length - s) // substitution / insertion / deletion
    val transposed =
        i + 1 < q.length && i + 1 < text.length &&
            text[i] == q[i + 1] && text[i + 1] == q[i] && rest(i + 2, i + 2)
    return transposed || rest(i + 1, i + 1) || rest(i, i + 1) || (i + 1 <= text.length && rest(i + 1, i))
}
