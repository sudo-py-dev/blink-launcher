package com.blink.launcher.core.prediction

import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SignalsAndWeekdayTest {
    private val zone = ZoneOffset.UTC

    private fun at(
        day: Int,
        hour: Int,
    ) = LocalDateTime.of(2026, 11, day, hour, 0).toInstant(zone).toEpochMilli()

    @Test fun sameWeekdayHabitBeatsOtherDays() {
        // Nov 2026: the 2nd, 9th and 16th are Mondays. "work" every Monday at 9, "game" on Tuesdays at 9.
        val history =
            listOf(2, 9, 16)
                .flatMap { d -> listOf(LaunchRecord("work", at(d, 9)), LaunchRecord("game", at(d + 1, 9))) }
                .sortedBy { it.timestamp }
        val p =
            Predictor(
                Weights(time = 0.0, transition = 0.0, recency = 0.0, frequency = 0.0, context = 0.0, justLeft = 0.0, weekday = 1.0),
                zone,
            )
        val monday = p.probabilities(history, setOf("work", "game"), at(23, 9))
        assertTrue(monday.getValue("work") > monday.getValue("game"))
    }

    @Test fun unreadNotificationLiftsAnAppAndFades() {
        val now = at(20, 12)
        val fresh = Signals(notifiedAt = mapOf("chat" to now - 60_000))
        val stale = Signals(notifiedAt = mapOf("chat" to now - 6 * 3_600_000L))
        assertTrue(fresh.boost("chat", now) > 1.0)
        assertTrue(stale.boost("chat", now) < 0.01)
        assertEquals(0.0, fresh.boost("other", now))
        val p = Predictor(Weights(), zone)
        val probs = p.probabilities(emptyList(), setOf("chat", "maps"), now, signals = fresh)
        assertTrue(probs.getValue("chat") > probs.getValue("maps"))
    }

    @Test fun screenTimeSaturates() {
        val s = Signals(dailyMinutes = mapOf("a" to 60.0, "b" to 600.0, "c" to 5.0))
        assertTrue(s.boost("b", 0) > s.boost("a", 0) && s.boost("a", 0) > s.boost("c", 0))
        assertTrue(s.boost("b", 0) < 1.0)
    }

    @Test fun oldSavedWeightsKeepTheirValues() {
        val old = listOf(2.0, 1.0, 1.0, 1.0, 1.0, 1.0)
        val w = assertNotNull(Weights.fromSaved(old))
        assertEquals(2.0, w.time)
        assertEquals(Weights().weekday, w.weekday)
        assertNull(Weights.fromSaved(List(Weights.SIZE + 1) { 1.0 }))
    }

    @Test fun weekendFollowsTheRegion() {
        assertEquals(setOf(DayOfWeek.FRIDAY, DayOfWeek.SATURDAY), Weekend.forRegion("IL"))
        assertEquals(setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY), Weekend.forRegion("US"))
    }
}
