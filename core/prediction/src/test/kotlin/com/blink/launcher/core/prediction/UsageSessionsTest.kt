package com.blink.launcher.core.prediction

import kotlin.test.Test
import kotlin.test.assertEquals

class UsageSessionsTest {
    private val self = "com.blink.launcher"
    private val launchable = setOf("maps", "chat", "mail")

    private fun collapse(
        vararg events: Pair<String, Long>,
        blink: List<UsageLaunch> = emptyList(),
    ) = UsageSessions
        .collapse(
            events.map {
                ResumeEvent(it.first, it.second)
            },
            { it in launchable },
            self,
            blink,
        ).map { it.packageName }

    @Test fun screenChangesInOneAppAreOneSession() =
        assertEquals(
            listOf("maps"),
            collapse(
                "maps" to 0,
                "maps" to 5_000,
                "maps" to 9_000,
            ),
        )

    @Test fun transientShareSheetIsDropped() =
        assertEquals(
            listOf("chat"),
            collapse("chat" to 0, "android.share" to 10_000, "chat" to 11_000),
        )

    @Test fun realSwitchesAreKept() =
        assertEquals(
            listOf("chat", "maps", "chat"),
            collapse(
                "chat" to 0,
                self to 10_000,
                "maps" to 12_000,
                self to 30_000,
                "chat" to 35_000,
            ),
        )

    @Test fun blinkLoggedLaunchesAreNotCountedTwice() =
        assertEquals(
            listOf("mail"),
            collapse("chat" to 1_000, "mail" to 20_000, blink = listOf(UsageLaunch("chat", 0))),
        )

    @Test fun nonLaunchablePackagesAreDropped() =
        assertEquals(
            listOf("maps"),
            collapse(
                "com.android.systemui" to 0,
                "maps" to 10_000,
            ),
        )
}
