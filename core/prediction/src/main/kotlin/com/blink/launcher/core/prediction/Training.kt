package com.blink.launcher.core.prediction

import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/** Replay metrics on a held-out window; live hit rate is inflated because slots shape what you open. */
data class ReplayResult(
    val hitAt1: Double,
    val hitAt5: Double,
    val mrr: Double,
    val churnPerDay: Double,
    val launches: Int,
)

/**
 * Nightly fit: maximize the log-likelihood of each logged launch against all apps seen in the log,
 * in its context, with L2 regularisation, by L-BFGS. Weights ship only if replay hit@5 on the last
 * 7 days does not drop.
 */
data class FitOutcome(
    val weights: Weights,
    val accepted: Boolean,
    val before: ReplayResult,
    val after: ReplayResult,
)

object Training {
    /**
     * The nightly job: fit on everything older than the last [holdoutDays], replay both weight sets
     * on those days, and keep [current] unless the new weights are at least as good on hit@5.
     */
    fun fitGated(
        history: List<LaunchRecord>,
        current: Weights,
        zone: ZoneId = ZoneId.systemDefault(),
        holdoutDays: Int = 7,
        stopped: () -> Boolean = { false },
    ): FitOutcome {
        val before = replay(history, current, zone, holdoutDays)
        val cutoff = (history.lastOrNull()?.timestamp ?: 0) - TimeUnit.DAYS.toMillis(holdoutDays.toLong())
        val training = history.filter { it.timestamp < cutoff }
        if (training.size < MIN_TRAINING || stopped()) return FitOutcome(current, false, before, before)
        val candidate = fit(training, current, zone, stopped = stopped)
        // A fit cut short is half-trained: keep the current weights.
        if (stopped()) return FitOutcome(current, false, before, before)
        val after = replay(history, candidate, zone, holdoutDays)
        val accepted =
            after.launches > 0 && candidate.toArray().all { it.isFinite() } &&
                after.hitAt5 >= before.hitAt5 && after.mrr >= before.mrr && after.hitAt1 >= before.hitAt1
        return FitOutcome(if (accepted) candidate else current, accepted, before, after)
    }

    private const val MIN_TRAINING = 100

    fun fit(
        history: List<LaunchRecord>,
        initial: Weights = Weights(),
        zone: ZoneId = ZoneId.systemDefault(),
        l2: Double = 1e-3,
        iterations: Int = 50,
        maxExamples: Int = 3_000,
        stopped: () -> Boolean = { false },
    ): Weights {
        val examples = examples(history, zone, maxExamples)
        if (examples.isEmpty()) return initial
        val objective = { w: DoubleArray -> negLogLikelihood(examples, w, l2) }
        return Weights.of(lbfgs(initial.toArray(), objective, iterations, stopped = stopped))
    }

    /** Replays the last [days] of [history]: slots computed before each launch, as on device. */
    fun replay(
        history: List<LaunchRecord>,
        weights: Weights,
        zone: ZoneId = ZoneId.systemDefault(),
        days: Int = 7,
    ): ReplayResult {
        if (history.size < 2) return ReplayResult(0.0, 0.0, 0.0, 0.0, 0)
        val predictor = Predictor(weights, zone)
        val apps = history.map { it.appId }.toSet()
        val start = history.last().timestamp - TimeUnit.DAYS.toMillis(days.toLong())
        val assigner = SlotAssigner()
        var hits1 = 0
        var hits5 = 0
        var rr = 0.0
        var n = 0
        var churnStart = -1
        for (i in 1 until history.size) {
            val event = history[i]
            val probs = predictor.probabilities(history.subList(0, i), apps, event.timestamp, event.context)
            val slots = assigner.update(probs)
            if (event.timestamp < start) continue
            if (churnStart < 0) churnStart = assigner.changes
            n++
            if (slots.firstOrNull() == event.appId) hits1++
            if (event.appId in slots) hits5++
            val rank = probs.entries.sortedByDescending { it.value }.indexOfFirst { it.key == event.appId }
            if (rank >= 0) rr += 1.0 / (rank + 1)
        }
        if (n == 0) return ReplayResult(0.0, 0.0, 0.0, 0.0, 0)
        return ReplayResult(
            hits1.toDouble() / n,
            hits5.toDouble() / n,
            rr / n,
            (assigner.changes - churnStart).toDouble() / days,
            n,
        )
    }

    private class Example(
        val features: Array<DoubleArray>,
        val target: Int,
    )

    private fun examples(
        history: List<LaunchRecord>,
        zone: ZoneId,
        maxExamples: Int,
    ): List<Example> {
        val apps = history.map { it.appId }.distinct()
        val first = (history.size - maxExamples).coerceAtLeast(1)
        return (first until history.size).map { i ->
            val event = history[i]
            val fx = FeatureExtractor(history.subList(0, i), zone, event.timestamp, event.context)
            Example(Array(apps.size) { fx.of(apps[it]) }, apps.indexOf(event.appId))
        }
    }

    /** Mean negative log-likelihood + L2, and its gradient. */
    private fun negLogLikelihood(
        examples: List<Example>,
        w: DoubleArray,
        l2: Double,
    ): Pair<Double, DoubleArray> {
        val grad = DoubleArray(w.size)
        var loss = 0.0
        val scores = DoubleArray(examples.first().features.size)
        for (ex in examples) {
            var max = Double.NEGATIVE_INFINITY
            for (j in ex.features.indices) {
                scores[j] = dot(w, ex.features[j])
                if (scores[j] > max) max = scores[j]
            }
            var sum = 0.0
            for (j in ex.features.indices) sum += exp(scores[j] - max)
            loss += -(scores[ex.target] - max - ln(sum))
            for (j in ex.features.indices) {
                val p = exp(scores[j] - max) / sum
                val coef = p - if (j == ex.target) 1.0 else 0.0
                val f = ex.features[j]
                for (k in w.indices) grad[k] += coef * f[k]
            }
        }
        val n = examples.size
        for (k in w.indices) {
            grad[k] = grad[k] / n + 2 * l2 * w[k]
            loss += n * l2 * w[k] * w[k]
        }
        return loss / n to grad
    }
}

/** Limited-memory BFGS (m = 5) with a backtracking Armijo line search. */
private fun lbfgs(
    start: DoubleArray,
    f: (DoubleArray) -> Pair<Double, DoubleArray>,
    iterations: Int,
    memory: Int = 5,
    stopped: () -> Boolean = { false },
): DoubleArray {
    var x = start.copyOf()
    var (fx, g) = f(x)
    val s = ArrayDeque<DoubleArray>()
    val y = ArrayDeque<DoubleArray>()
    repeat(iterations) {
        // Checked once per step: the job is stopped when the phone is unplugged or used.
        if (stopped()) return x
        // Two-loop recursion for the search direction.
        val q = g.copyOf()
        val alphas = DoubleArray(s.size)
        for (i in s.indices.reversed()) {
            val rho = 1.0 / dot(y[i], s[i])
            alphas[i] = rho * dot(s[i], q)
            for (k in q.indices) q[k] -= alphas[i] * y[i][k]
        }
        val gamma = if (s.isEmpty()) 1.0 else dot(s.last(), y.last()) / dot(y.last(), y.last())
        for (k in q.indices) q[k] *= gamma
        for (i in s.indices) {
            val rho = 1.0 / dot(y[i], s[i])
            val beta = rho * dot(y[i], q)
            for (k in q.indices) q[k] += s[i][k] * (alphas[i] - beta)
        }
        val direction = DoubleArray(q.size) { -q[it] }
        var step = 1.0
        val slope = dot(g, direction)
        if (slope >= 0) return x
        var next: DoubleArray
        var result: Pair<Double, DoubleArray>
        while (true) {
            next = DoubleArray(x.size) { x[it] + step * direction[it] }
            result = f(next)
            if (result.first <= fx + 1e-4 * step * slope || step < 1e-8) break
            step /= 2
        }
        val sk = DoubleArray(x.size) { next[it] - x[it] }
        val yk = DoubleArray(x.size) { result.second[it] - g[it] }
        if (dot(sk, yk) > 1e-10) {
            s.addLast(sk)
            y.addLast(yk)
            if (s.size > memory) {
                s.removeFirst()
                y.removeFirst()
            }
        }
        val improvement = abs(fx - result.first)
        x = next
        fx = result.first
        g = result.second
        if (improvement < 1e-9 || sqrt(dot(g, g)) < 1e-6) return x
    }
    return x
}
