package com.blink.launcher.core.prediction

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min

/** One logged launch. [appId] is the flattened AppKey. */
data class LaunchRecord(
    val appId: String,
    val timestamp: Long,
)

/** Hand-tuned day-1 weights from the plan; the nightly fit (phase 5) replaces them. */
data class Weights(
    val time: Double = 1.0,
    val transition: Double = 1.2,
    val recency: Double = 0.8,
    val frequency: Double = 0.6,
    val context: Double = 0.5,
    val justLeft: Double = 0.3,
)

/**
 * Explainable on-device ranker: hand-built features per candidate, one softmax over all of them.
 * Context and just-left features are 0 until usage access and context signals land (phase 5).
 */
class Predictor(
    private val weights: Weights = Weights(),
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    /** Probability per candidate, summing to 1. [history] must be in timestamp order. */
    fun probabilities(
        history: List<LaunchRecord>,
        candidates: Collection<String>,
        now: Long,
    ): Map<String, Double> {
        if (candidates.isEmpty()) return emptyMap()
        val stats = HistoryStats(history, zone, now)
        val nowHour = hourOf(now, zone)
        val nowWeekend = isWeekend(now, zone)
        val previous = history.lastOrNull()?.appId
        val scores =
            candidates.associateWith { app ->
                weights.time * stats.timeOfDay(app, nowHour, nowWeekend) +
                    weights.transition * stats.transition(previous, app) +
                    weights.recency * stats.recency(app, now) +
                    weights.frequency * stats.frequency(app)
            }
        val max = scores.values.max()
        val exps = scores.mapValues { exp(it.value - max) }
        val sum = exps.values.sum()
        return exps.mapValues { it.value / sum }
    }
}

private class HistoryStats(
    history: List<LaunchRecord>,
    zone: ZoneId,
    now: Long,
) {
    private val hours = HashMap<String, MutableList<Double>>()
    private val weekendHours = HashMap<String, MutableList<Double>>()
    private val last = HashMap<String, Long>()
    private val count28 = HashMap<String, Int>()
    private val transitions = HashMap<String, HashMap<String, Int>>()
    private val fromCounts = HashMap<String, Int>()
    private val total: Int = history.size

    init {
        val since = now - TimeUnit.DAYS.toMillis(FREQUENCY_DAYS)
        var prev: String? = null
        for (r in history) {
            val target = if (isWeekend(r.timestamp, zone)) weekendHours else hours
            target.getOrPut(r.appId) { ArrayList() } += hourOf(r.timestamp, zone)
            last[r.appId] = r.timestamp
            if (r.timestamp >= since) count28.merge(r.appId, 1, Int::plus)
            if (prev != null) {
                transitions.getOrPut(prev) { HashMap() }.merge(r.appId, 1, Int::plus)
                fromCounts.merge(prev, 1, Int::plus)
            }
            prev = r.appId
        }
    }

    /** Circular kernel density (σ ≈ 1 h) over this app's past launch hours, same day type. */
    fun timeOfDay(
        app: String,
        hour: Double,
        weekend: Boolean,
    ): Double {
        val list = (if (weekend) weekendHours else hours)[app] ?: return 0.0
        var sum = 0.0
        for (h in list) {
            val d = abs(h - hour).let { min(it, HOURS_PER_DAY - it) }
            sum += exp(-d * d / (2 * SIGMA_HOURS * SIGMA_HOURS))
        }
        return ln(1.0 + sum)
    }

    /** P(app | previous app), Markov counts smoothed toward the app's overall share. */
    fun transition(
        previous: String?,
        app: String,
    ): Double {
        val prior = ((count28[app] ?: 0) + 1).toDouble() / (total + 1)
        if (previous == null) return prior
        val c = transitions[previous]?.get(app) ?: 0
        val n = fromCounts[previous] ?: 0
        return (c + SMOOTHING * prior) / (n + SMOOTHING)
    }

    /** exp(−Δt / τ) with a 3-day half-life. */
    fun recency(
        app: String,
        now: Long,
    ): Double {
        val t = last[app] ?: return 0.0
        return exp(-(now - t).coerceAtLeast(0) / TAU_MS)
    }

    fun frequency(app: String): Double = ln(1.0 + (count28[app] ?: 0))

    private companion object {
        const val FREQUENCY_DAYS = 28L
        const val HOURS_PER_DAY = 24.0
        const val SIGMA_HOURS = 1.0
        const val SMOOTHING = 1.0
        val TAU_MS = TimeUnit.DAYS.toMillis(3) / ln(2.0)
    }
}

private fun hourOf(
    epochMs: Long,
    zone: ZoneId,
): Double {
    val t = Instant.ofEpochMilli(epochMs).atZone(zone)
    return t.hour + t.minute / 60.0
}

private fun isWeekend(
    epochMs: Long,
    zone: ZoneId,
): Boolean {
    val day = Instant.ofEpochMilli(epochMs).atZone(zone).dayOfWeek
    return day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY
}
