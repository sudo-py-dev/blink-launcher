package com.blink.launcher.core.prediction

import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PredictionRobustnessTest {
    @Test fun futureEventsDoNotLeakIntoPredictions() {
        val predictor = Predictor(zone = ZoneOffset.UTC)
        val history = listOf(LaunchRecord("mail", 100), LaunchRecord("chat", 200))
        assertEquals(
            predictor.probabilities(history.take(1), listOf("mail", "chat"), 150),
            predictor.probabilities(history.reversed(), listOf("mail", "chat"), 150),
        )
    }

    @Test fun invalidUsageAndSavedWeightsCannotPoisonScores() {
        assertNull(Weights.fromSaved(listOf(Double.NaN)))
        assertNull(Weights.fromSaved(listOf(Double.POSITIVE_INFINITY)))
        for (minutes in listOf(-2.0, Double.NaN, Double.POSITIVE_INFINITY)) {
            val probabilities =
                Predictor().probabilities(
                    emptyList(),
                    listOf("a", "b"),
                    0,
                    signals = Signals(dailyMinutes = mapOf("a" to minutes)),
                )
            assertTrue(probabilities.values.all { it.isFinite() })
            assertEquals(1.0, probabilities.values.sum(), 1e-10)
        }
    }

    @Test fun oldSessionsDoNotCreateNextAppTransitions() {
        val now = 10 * 3_600_000L
        val features =
            FeatureExtractor(
                listOf(LaunchRecord("a", 0), LaunchRecord("b", 1), LaunchRecord("a", 2), LaunchRecord("b", 3)),
                ZoneOffset.UTC,
                now,
                LaunchContext(),
            )
        // No active session: use the smoothed frequency prior, not P(a | b).
        assertEquals(3.0 / 5, features.of("a")[1])
    }
}
