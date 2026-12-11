package com.blink.launcher.core.data.dots

import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AffectsDotsTest {
    @Test fun aProgressBarUpdateIsIgnored() = assertFalse(affectsDots(ongoing = true, key = "download", counted = setOf("chat")))

    @Test fun aMessageAlwaysCounts() = assertTrue(affectsDots(ongoing = false, key = "chat", counted = emptySet()))

    @Test fun aCountedNotificationTurningOngoingStillClearsItsDot() =
        assertTrue(affectsDots(ongoing = true, key = "chat", counted = setOf("chat")))
}
