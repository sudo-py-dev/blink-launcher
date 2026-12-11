package com.blink.launcher.core.prediction

import java.time.LocalDate
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Replays a synthetic 4-week log with daily routines plus noise across 40 apps and checks the
 * plan's targets: hit@5 ≥ 65% after the first week, slot churn ≤ 6 changes per day.
 */
class ReplayTest {
    private val zone = ZoneOffset.UTC

    private fun fixtureLog(): List<LaunchRecord> {
        val rnd = Random(42)
        val noise = (1..34).map { "noise$it" }
        val log = ArrayList<LaunchRecord>()
        val start =
            LocalDate
                .of(2026, 1, 5)
                .atStartOfDay(zone)
                .toInstant()
                .toEpochMilli()
        for (day in 0 until 28) {
            val dayStart = start + TimeUnit.DAYS.toMillis(day.toLong())

            fun at(
                hour: Double,
                app: String,
            ) = log.add(LaunchRecord(app, dayStart + (hour * 3_600_000).toLong()))
            val weekend = day % 7 >= 5
            at(7.0 + rnd.nextDouble(0.5), "news")
            if (!weekend) at(8.2 + rnd.nextDouble(0.3), "maps")
            repeat(10) { at(8.0 + rnd.nextDouble(14.0), "chat") }
            repeat(3) { at(9.0 + rnd.nextDouble(10.0), "mail") }
            at(12.5 + rnd.nextDouble(0.5), "food")
            at(21.0 + rnd.nextDouble(1.0), "video")
            repeat(4) { at(8.0 + rnd.nextDouble(14.0), noise[rnd.nextInt(noise.size)]) }
        }
        return log.sortedBy { it.timestamp }
    }

    @Test fun gatedFitNeverShipsWorseWeights() {
        val outcome = Training.fitGated(fixtureLog(), Weights(), zone)
        println(
            "replay gate accepted=${outcome.accepted} before=%.3f after=%.3f".format(
                outcome.before.hitAt5,
                outcome.after.hitAt5,
            ),
        )
        val shipped = if (outcome.accepted) outcome.after else outcome.before
        assertTrue(shipped.hitAt5 >= outcome.before.hitAt5)
        assertTrue(outcome.before.mrr > 0.0)
    }

    @Test fun aFitStoppedMidwayKeepsTheCurrentWeights() {
        val current = Weights()
        var checks = 0
        // Stops after a few optimizer steps, as when the phone is unplugged during the nightly job.
        val outcome = Training.fitGated(fixtureLog(), current, zone, stopped = { ++checks > 3 })
        assertTrue(!outcome.accepted)
        assertTrue(outcome.weights.toArray().contentEquals(current.toArray()))
        assertTrue(checks in 4..6, "the optimizer must stop at its next step, checked $checks times")
    }

    @Test fun fitImprovesLikelihoodDirection() {
        // A log where only time of day matters: the fit must raise the time weight above recency.
        val w = Training.fit(fixtureLog(), Weights(time = 0.1, recency = 0.1), zone = zone, iterations = 30)
        assertTrue(w.time > 0.1, "time weight stayed at ${w.time}")
    }

    @Test fun meetsHitAt5AndChurnTargets() {
        val log = fixtureLog()
        val apps = log.map { it.appId }.toSet()
        val predictor = Predictor(zone = zone)
        val assigner = SlotAssigner()
        val warmupEnd = log.first().timestamp + TimeUnit.DAYS.toMillis(7)
        var hits = 0
        var total = 0
        var changesAtWarmup = 0
        for (i in 1 until log.size) {
            val event = log[i]
            val history = log.subList(0, i)
            val slots = assigner.update(predictor.probabilities(history, apps, event.timestamp))
            if (event.timestamp < warmupEnd) {
                changesAtWarmup = assigner.changes
                continue
            }
            total++
            if (event.appId in slots) hits++
        }
        val hitAt5 = hits.toDouble() / total
        val churnPerDay = (assigner.changes - changesAtWarmup) / 21.0
        println("replay hit@5=%.3f churn/day=%.2f".format(hitAt5, churnPerDay))
        assertTrue(hitAt5 >= 0.65, "hit@5 was $hitAt5")
        assertTrue(churnPerDay <= 6.0, "churn/day was $churnPerDay")
    }
}
