package com.blink.launcher.core.prediction.search

/** Shared evidence for ranking and auto-open. History stores manual choices, not automatic launches. */
object SearchLearning {
    /** Choices made by voice ("open X", then a tap on the list) are kept apart from typed search. */
    const val VOICE_PREFIX = "voice:"

    /** The learned-choice key for an app name said aloud. */
    fun voiceKey(spoken: String): String = VOICE_PREFIX + TextNormalizer.normalize(spoken.trim())

    /** Transfer learning between a prefix and its extensions; short ambiguous stems stay isolated. */
    fun scores(
        query: String,
        history: Map<String, Map<String, Int>>,
    ): Map<String, Int> {
        val q = TextNormalizer.normalize(query.trim())
        if (q.isEmpty()) return emptyMap()
        val out = HashMap<String, Int>()
        history.forEach { (raw, picks) ->
            if (raw.startsWith(VOICE_PREFIX)) return@forEach
            val typed = TextNormalizer.normalize(raw.trim())
            val related =
                typed == q ||
                    (minOf(typed.length, q.length) >= 3 && (typed.startsWith(q) || q.startsWith(typed)))
            if (related) {
                picks.forEach { (id, count) ->
                    if (count > 0) out[id] = ((out[id] ?: 0).toLong() + count).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                }
            }
        }
        return out
    }

    /** Two consistent picks suffice; competing choices need a clear margin rather than a tie break. */
    fun preferred(
        scores: Map<String, Int>,
        eligible: Set<String>,
        minimum: Int = 2,
    ): String? {
        val ranked = scores.filterKeys { it in eligible }.entries.sortedByDescending { it.value }
        val best = ranked.firstOrNull() ?: return null
        val second = ranked.getOrNull(1)?.value ?: 0
        return best.key.takeIf { best.value >= minimum && best.value.toLong() >= 3L * second }
    }

    /** A sole exact app label is intentional even when weaker shortcut/setting results also exist. */
    fun exactApp(
        query: String,
        apps: Map<String, String>,
        otherLabels: List<String>,
    ): String? {
        val q = TextNormalizer.normalize(query.trim())
        if (q.length < 2) return null
        val exact = apps.filterValues { TextNormalizer.normalize(it.trim()) == q }
        if (exact.size != 1 || otherLabels.any { TextNormalizer.normalize(it.trim()) == q }) return null
        return exact.keys.single()
    }
}
