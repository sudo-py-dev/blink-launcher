package com.blink.launcher.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LearningLimitsTest {
    @Test fun worstCaseLogicalPayloadFitsFourMiB() {
        val launchBytes = LearningLimits.MAX_KEY_BYTES + LearningLimits.MAX_SOURCE_BYTES + 64
        val choiceBytes = LearningLimits.MAX_QUERY_BYTES + LearningLimits.MAX_KEY_BYTES + 64
        assertTrue(
            launchBytes.toLong() * LearningLimits.MAX_LAUNCH_ROWS + choiceBytes.toLong() * LearningLimits.MAX_CHOICE_ROWS <=
                LearningLimits.PAYLOAD_BUDGET_BYTES,
        )
    }

    @Test fun rejectsOversizedOrEmptyInputWithoutTruncatingIdentity() {
        assertFalse(LearningLimits.validKey("x".repeat(513)))
        assertFalse(LearningLimits.validQuery("מ".repeat(129)))
        assertFalse(LearningLimits.validQuery(""))
        assertTrue(LearningLimits.validQuery("מצלמה"))
        assertTrue(LearningLimits.validQuery("מ".repeat(128)))
    }

    @Test fun staleConfidenceDecaysAndExpiresWithoutOverflow() {
        val now = LearningLimits.CHOICE_KEEP_MS * 2
        assertEquals(16, LearningLimits.evidence(Int.MAX_VALUE, now, now))
        assertEquals(8, LearningLimits.evidence(16, now - LearningLimits.EVIDENCE_HALF_LIFE_MS, now))
        assertEquals(0, LearningLimits.evidence(16, now - LearningLimits.CHOICE_KEEP_MS, now))
        assertEquals(0, LearningLimits.evidence(-1, now, now))
        assertEquals(0, LearningLimits.evidence(16, Long.MIN_VALUE, now))
        assertEquals(0, LearningLimits.evidence(16, now + 1, now))
    }
}
