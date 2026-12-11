package com.blink.launcher.core.prediction

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min

/** Context at launch or scoring time. */
data class LaunchContext(
    val headset: Boolean = false,
    val charging: Boolean = false,
)

/** One logged launch. [appId] is the flattened AppKey, or "s:…" for a shortcut. */
data class LaunchRecord(
    val appId: String,
    val timestamp: Long,
    val context: LaunchContext = LaunchContext(),
)

/** Feature weights. Day 1 uses the plan's hand-tuned values; the nightly fit replaces them. */
data class Weights(
    val time: Double = 1.0,
    val transition: Double = 1.2,
    val recency: Double = 0.8,
    val frequency: Double = 0.6,
    val context: Double = 0.5,
    val justLeft: Double = 0.3,
    /** Same weekday, same hour: Tuesday-morning habits that weekday/weekend alone blurs. */
    val weekday: Double = 0.6,
) {
    fun toArray(): DoubleArray = doubleArrayOf(time, transition, recency, frequency, context, justLeft, weekday)

    companion object {
        const val SIZE = 7

        fun of(a: DoubleArray): Weights = Weights(a[0], a[1], a[2], a[3], a[4], a[5], a[6])

        /** Weights saved by an older version with fewer features: keep them, default the rest. */
        fun fromSaved(saved: List<Double>): Weights? {
            if (saved.isEmpty() || saved.size > SIZE || saved.any { !it.isFinite() }) return null
            val defaults = Weights().toArray()
            return of(DoubleArray(SIZE) { saved.getOrElse(it) { defaults[it] } })
        }
    }
}

/**
 * Live signals from the phone at scoring time. They exist only "now" (not in the launch history),
 * so they cannot be fitted nightly; they add to the learned score with fixed, conservative weights.
 * Keys are candidate ids (flattened AppKey).
 */
data class Signals(
    /** When the app's newest still-showing notification was posted. */
    val notifiedAt: Map<String, Long> = emptyMap(),
    /** Average minutes a day in the foreground over the last week, from usage access. */
    val dailyMinutes: Map<String, Double> = emptyMap(),
) {
    /** Extra score for [app] at [now]. */
    fun boost(
        app: String,
        now: Long,
    ): Double {
        var b = 0.0
        notifiedAt[app]?.let { at ->
            // An unread message is the strongest "about to open" sign, fading over ~45 minutes.
            val age = (now - at).coerceAtLeast(0)
            b += NOTIFICATION_WEIGHT * exp(-age / NOTIFICATION_TAU_MS)
        }
        dailyMinutes[app]?.let { minutes ->
            // Screen time says "important to you" even for apps opened from outside Blink.
            val boundedMinutes = (minutes.takeIf { it.isFinite() } ?: 0.0).coerceIn(0.0, 1440.0)
            b += USAGE_WEIGHT * ln(1.0 + boundedMinutes) / ln(1.0 + USAGE_SATURATION_MINUTES)
        }
        return b
    }

    private companion object {
        const val NOTIFICATION_WEIGHT = 1.5
        const val NOTIFICATION_TAU_MS = 45 * 60 * 1000.0
        const val USAGE_WEIGHT = 0.6
        const val USAGE_SATURATION_MINUTES = 60.0
    }
}

/**
 * Explainable on-device ranker: hand-built features per candidate, one softmax over all of them.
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
        context: LaunchContext = LaunchContext(),
        signals: Signals = Signals(),
    ): Map<String, Double> {
        if (candidates.isEmpty()) return emptyMap()
        val features = FeatureExtractor(history, zone, now, context)
        val w = weights.toArray()
        val scores = candidates.associateWith { app -> dot(w, features.of(app)) + signals.boost(app, now) }
        return softmax(scores)
    }
}

internal fun dot(
    w: DoubleArray,
    f: DoubleArray,
): Double {
    var s = 0.0
    for (i in w.indices) s += w[i] * f[i]
    return s
}

internal fun <K> softmax(scores: Map<K, Double>): Map<K, Double> {
    val max = scores.values.max()
    val exps = scores.mapValues { exp(it.value - max) }
    val sum = exps.values.sum()
    return exps.mapValues { it.value / sum }
}

/** Builds the feature vector of any candidate from the history before [now]. */
internal class FeatureExtractor(
    history: List<LaunchRecord>,
    private val zone: ZoneId,
    private val now: Long,
    private val context: LaunchContext,
) {
    private val history = history.filter { it.timestamp <= now }.sortedBy { it.timestamp }
    private val hours = HashMap<String, MutableList<Double>>()
    private val weekendHours = HashMap<String, MutableList<Double>>()

    /** Launch hours per app and day of the week (1 = Monday … 7 = Sunday). */
    private val dayHours = HashMap<String, HashMap<Int, MutableList<Double>>>()
    private val last = HashMap<String, Long>()
    private val count28 = HashMap<String, Int>()
    private val headsetCount = HashMap<String, Int>()
    private val chargingCount = HashMap<String, Int>()
    private val totalCount = HashMap<String, Int>()
    private val transitions = HashMap<String, HashMap<String, Int>>()
    private val fromCounts = HashMap<String, Int>()
    private val total = this.history.size
    private val headsetRate: Double
    private val chargingRate: Double
    private val previous: LaunchRecord? = this.history.lastOrNull()
    private val nowHour = hourOf(now, zone)
    private val nowWeekend = isWeekend(now, zone)
    private val nowDay = dayOf(now, zone)

    init {
        val since = now - TimeUnit.DAYS.toMillis(FREQUENCY_DAYS)
        var prev: LaunchRecord? = null
        var headsets = 0
        var charges = 0
        for (r in this.history) {
            val target = if (isWeekend(r.timestamp, zone)) weekendHours else hours
            val hour = hourOf(r.timestamp, zone)
            target.getOrPut(r.appId) { ArrayList() } += hour
            dayHours.getOrPut(r.appId) { HashMap() }.getOrPut(dayOf(r.timestamp, zone)) { ArrayList() } += hour
            last[r.appId] = r.timestamp
            totalCount.merge(r.appId, 1, Int::plus)
            if (r.context.headset) {
                headsetCount.merge(r.appId, 1, Int::plus)
                headsets++
            }
            if (r.context.charging) {
                chargingCount.merge(r.appId, 1, Int::plus)
                charges++
            }
            if (r.timestamp >= since) count28.merge(r.appId, 1, Int::plus)
            if (prev != null && r.timestamp - prev.timestamp <= TRANSITION_SESSION_MS) {
                transitions.getOrPut(prev.appId) { HashMap() }.merge(r.appId, 1, Int::plus)
                fromCounts.merge(prev.appId, 1, Int::plus)
            }
            prev = r
        }
        headsetRate = if (total == 0) 0.0 else headsets.toDouble() / total
        chargingRate = if (total == 0) 0.0 else charges.toDouble() / total
    }

    fun of(app: String): DoubleArray =
        doubleArrayOf(
            timeOfDay(app),
            transition(app),
            recency(app),
            frequency(app),
            contextLift(app),
            justLeft(app),
            sameWeekday(app),
        )

    /** Circular kernel density (σ ≈ 1 h) over this app's past launch hours, same day type. */
    private fun timeOfDay(app: String): Double = hourDensity((if (nowWeekend) weekendHours else hours)[app])

    /** The same density, only over launches on today's day of the week. */
    private fun sameWeekday(app: String): Double = hourDensity(dayHours[app]?.get(nowDay))

    private fun hourDensity(list: List<Double>?): Double {
        if (list == null) return 0.0
        var sum = 0.0
        for (h in list) {
            val d = abs(h - nowHour).let { min(it, HOURS_PER_DAY - it) }
            sum += exp(-d * d / (2 * SIGMA_HOURS * SIGMA_HOURS))
        }
        return ln(1.0 + sum)
    }

    /** P(app | previous app), Markov counts smoothed toward the app's overall share. */
    private fun transition(app: String): Double {
        val prior = ((count28[app] ?: 0) + 1).toDouble() / (total + 1)
        val recent = previous?.takeIf { now - it.timestamp <= TRANSITION_SESSION_MS } ?: return prior
        val previousApp = recent.appId
        val c = transitions[previousApp]?.get(app) ?: 0
        val n = fromCounts[previousApp] ?: 0
        return (c + SMOOTHING * prior) / (n + SMOOTHING)
    }

    /** exp(−Δt / τ) with a 3-day half-life. */
    private fun recency(app: String): Double {
        val t = last[app] ?: return 0.0
        return exp(-(now - t).coerceAtLeast(0) / TAU_MS)
    }

    private fun frequency(app: String): Double = ln(1.0 + (count28[app] ?: 0))

    /** How much more often this app is opened in the current headset/charging state than apps overall. */
    private fun contextLift(app: String): Double {
        val n = totalCount[app] ?: return 0.0
        val h = (headsetCount[app] ?: 0).toDouble() / n
        val c = (chargingCount[app] ?: 0).toDouble() / n
        val headsetLift = if (context.headset) h - headsetRate else headsetRate - h
        val chargingLift = if (context.charging) c - chargingRate else chargingRate - c
        return (headsetLift + chargingLift) / 2
    }

    /** 1 if this is the app you just left (last launch, under 10 minutes ago). */
    private fun justLeft(app: String): Double {
        val p = previous ?: return 0.0
        return if (p.appId == app && now - p.timestamp < JUST_LEFT_MS) 1.0 else 0.0
    }

    private companion object {
        val TRANSITION_SESSION_MS = TimeUnit.MINUTES.toMillis(30)
        const val FREQUENCY_DAYS = 28L
        const val HOURS_PER_DAY = 24.0
        const val SIGMA_HOURS = 1.0
        const val SMOOTHING = 1.0
        val TAU_MS = TimeUnit.DAYS.toMillis(3) / ln(2.0)
        val JUST_LEFT_MS = TimeUnit.MINUTES.toMillis(10)
    }
}

private fun hourOf(
    epochMs: Long,
    zone: ZoneId,
): Double {
    val t = Instant.ofEpochMilli(epochMs).atZone(zone)
    return t.hour + t.minute / 60.0
}

private fun dayOf(
    epochMs: Long,
    zone: ZoneId,
): Int =
    Instant
        .ofEpochMilli(epochMs)
        .atZone(zone)
        .dayOfWeek.value

private fun isWeekend(
    epochMs: Long,
    zone: ZoneId,
): Boolean = Instant.ofEpochMilli(epochMs).atZone(zone).dayOfWeek in Weekend.local

/** Which days are the weekend where the phone is set: Friday–Saturday in Israel, for example. */
object Weekend {
    private val fridaySaturday = setOf("IL", "SA", "AE", "QA", "KW", "BH", "OM", "JO", "EG", "IQ", "DZ", "LY", "SD", "YE", "SY")
    private val friday = setOf("IR", "AF")

    fun forRegion(country: String): Set<DayOfWeek> =
        when (country.uppercase()) {
            in fridaySaturday -> setOf(DayOfWeek.FRIDAY, DayOfWeek.SATURDAY)
            in friday -> setOf(DayOfWeek.FRIDAY)
            else -> setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
        }

    /** Read once: the region rarely changes while Blink runs. */
    val local: Set<DayOfWeek> by lazy { forRegion(Locale.getDefault().country) }
}
