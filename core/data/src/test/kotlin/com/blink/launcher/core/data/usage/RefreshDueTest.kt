package com.blink.launcher.core.data.usage

import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RefreshDueTest {
    private val minute = 60_000L
    private val hour = 60 * minute

    private fun due(
        age: Long,
        saver: Boolean = false,
    ) = refreshDue(last = 1_000_000_000L, now = 1_000_000_000L + age, interval = 5 * minute, powerSave = saver, saverMaxAge = 6 * hour)

    @Test fun waitsForTheInterval() {
        assertFalse(due(4 * minute))
        assertTrue(due(5 * minute))
    }

    @Test fun batterySaverWaitsLonger() {
        assertFalse(due(2 * hour, saver = true))
        assertTrue(due(7 * hour, saver = true))
    }

    @Test fun aClockSetBackDoesNotStopRefreshes() = assertTrue(due(-3 * 24 * hour))
}
