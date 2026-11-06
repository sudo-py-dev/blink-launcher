package com.blink.launcher.core.prediction.search

import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Small character n-gram TF-IDF retrieval model fitted to the installed app vocabulary.
 * No downloads or inference runtime. Used only for suggestions: it never authorizes an action.
 * Training happens when the vocabulary changes, not on every spoken query.
 */
class TinyTextModel<T>(
    examples: List<Pair<T, String>>,
) {
    private val documents = examples.map { it.first to grams(it.second) }
    private val idf =
        documents
            .flatMap { it.second }
            .groupingBy { it }
            .eachCount()
            .mapValues { (_, count) -> ln(1.0 + documents.size.toDouble() / count) }
    private val vectors = documents.map { (value, words) -> value to vector(words) }

    fun suggest(
        text: String,
        limit: Int = 4,
    ): List<T> {
        if (limit <= 0 || TextNormalizer.normalize(text).length < 3) return emptyList()
        val query = vector(grams(text))
        if (query.isEmpty()) return emptyList()
        return vectors
            .map { (value, vector) ->
                value to query.entries.sumOf { (gram, weight) -> weight * (vector[gram] ?: 0.0) }
            }.filter { it.second >= 0.45 }
            .sortedByDescending { it.second }
            .map { it.first }
            .distinct()
            .take(limit)
    }

    private fun vector(grams: Set<String>): Map<String, Double> {
        val weights = grams.mapNotNull { gram -> idf[gram]?.let { gram to it } }.toMap()
        val norm = sqrt(weights.values.sumOf { it * it })
        return if (norm == 0.0) emptyMap() else weights.mapValues { it.value / norm }
    }

    private fun grams(text: String): Set<String> =
        TextNormalizer
            .words(text)
            .flatMap { word ->
                val padded = "^$word$"
                (2..3).flatMap { size -> padded.windowed(size) }
            }.toSet()
}
