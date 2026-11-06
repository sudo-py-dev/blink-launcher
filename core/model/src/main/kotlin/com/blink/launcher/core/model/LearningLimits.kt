package com.blink.launcher.core.model

import java.util.concurrent.TimeUnit

/** Bounds learning payload independently of home layout, contacts, and user settings. */
object LearningLimits {
    const val MAX_LAUNCH_ROWS = 6_000
    const val MAX_CHOICE_ROWS = 512
    const val MAX_KEY_BYTES = 512
    const val MAX_SOURCE_BYTES = 32
    const val MAX_QUERY_BYTES = 256
    const val MAX_QUERY_CHARS = 128
    const val MAX_CHOICE_COUNT = 16
    const val PAYLOAD_BUDGET_BYTES = 4 * 1024 * 1024
    val LAUNCH_KEEP_MS = TimeUnit.DAYS.toMillis(28)
    val CHOICE_KEEP_MS = TimeUnit.DAYS.toMillis(60)
    val EVIDENCE_HALF_LIFE_MS = TimeUnit.DAYS.toMillis(14)

    fun validKey(key: String): Boolean = fits(key, MAX_KEY_BYTES)

    fun validSource(source: String): Boolean = fits(source, MAX_SOURCE_BYTES)

    fun validQuery(query: String): Boolean = query.length <= MAX_QUERY_CHARS && fits(query, MAX_QUERY_BYTES)

    /** Read-time aging avoids rewriting every counter each day and never increases confidence. */
    fun evidence(
        count: Int,
        lastUsed: Long,
        now: Long,
    ): Int {
        if (now < 0 || lastUsed < 0 || lastUsed > now) return 0
        val age = now - lastUsed
        if (age >= CHOICE_KEEP_MS || count <= 0) return 0
        val halves = (age / EVIDENCE_HALF_LIFE_MS).toInt().coerceAtMost(30)
        return (count.coerceAtMost(MAX_CHOICE_COUNT) shr halves).coerceAtLeast(1)
    }

    private fun fits(
        text: String,
        maxBytes: Int,
    ): Boolean = text.isNotEmpty() && text.length <= maxBytes && text.toByteArray(Charsets.UTF_8).size <= maxBytes
}
