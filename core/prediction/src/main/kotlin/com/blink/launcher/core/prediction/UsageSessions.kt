package com.blink.launcher.core.prediction

/** One ACTIVITY_RESUMED event from usage stats. */
data class ResumeEvent(
    val packageName: String,
    val timestamp: Long,
)

/** A foreground session that counts as a launch. */
data class UsageLaunch(
    val packageName: String,
    val timestamp: Long,
)

/**
 * Collapses raw resume events into foreground sessions, one per real launch:
 * - repeated resumes of the same package (in-app screen changes) are one session;
 * - a visit to another package shorter than [mergeGapMs] that returns to the previous one
 *   (share sheet, permission dialog, return from recents) is dropped;
 * - Blink itself and non-launchable packages are removed;
 * - sessions within [mergeGapMs] of a launch Blink already logged are de-duplicated.
 */
object UsageSessions {
    fun collapse(
        events: List<ResumeEvent>,
        isLaunchable: (String) -> Boolean,
        selfPackage: String,
        blinkLaunches: List<UsageLaunch>,
        mergeGapMs: Long = 2_000,
    ): List<UsageLaunch> {
        val sessions = ArrayList<UsageLaunch>()
        var current: UsageLaunch? = null
        var previous: UsageLaunch? = null
        for (e in events.sortedBy { it.timestamp }) {
            val cur = current
            if (cur != null && e.packageName == cur.packageName) continue
            val prev = previous
            if (cur != null && prev != null && e.packageName == prev.packageName &&
                e.timestamp - cur.timestamp < mergeGapMs
            ) {
                // A transient visit: back to where we were, as if it never happened.
                if (sessions.lastOrNull() == cur) sessions.removeAt(sessions.lastIndex)
                current = prev
                previous = null
                continue
            }
            val session = UsageLaunch(e.packageName, e.timestamp)
            previous = cur
            current = session
            sessions += session
        }
        val blinkByPackage = blinkLaunches.groupBy({ it.packageName }, { it.timestamp })
        return sessions.filter { s ->
            s.packageName != selfPackage &&
                isLaunchable(s.packageName) &&
                blinkByPackage[s.packageName].orEmpty().none { kotlin.math.abs(it - s.timestamp) < mergeGapMs }
        }
    }
}
