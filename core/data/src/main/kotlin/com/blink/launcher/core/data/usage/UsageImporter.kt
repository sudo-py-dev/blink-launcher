package com.blink.launcher.core.data.usage

import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import com.blink.launcher.core.data.apps.AppsRepository
import com.blink.launcher.core.data.db.LaunchEventDao
import com.blink.launcher.core.data.db.LaunchEventEntity
import com.blink.launcher.core.data.state.AppStateRepository
import com.blink.launcher.core.model.LaunchSource
import com.blink.launcher.core.model.LearningLimits
import com.blink.launcher.core.prediction.ResumeEvent
import com.blink.launcher.core.prediction.UsageLaunch
import com.blink.launcher.core.prediction.UsageSessions
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * With usage access (opt-in), adds launches made outside Blink to the log: raw resume events are
 * collapsed into sessions and de-duplicated against Blink's own launches. The first import takes
 * whatever history the OS kept (often 1–2 weeks).
 */
@Singleton
class UsageImporter
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val apps: AppsRepository,
        private val launches: LaunchEventDao,
        private val state: AppStateRepository,
    ) {
        private val mutex = Mutex()
        private val power = context.getSystemService(PowerManager::class.java)

        @Volatile
        private var minutesCache: Map<String, Double> = emptyMap()

        @Volatile
        private var minutesAt = 0L

        /**
         * Battery rule shared by every refresh here: at most every [interval], and in Battery
         * Saver only when the data is older than [SAVER_MAX_AGE_MS]. No timers, no wake-ups:
         * refreshes only happen when home is shown anyway.
         */
        private fun due(
            last: Long,
            now: Long,
            interval: Long,
        ): Boolean = refreshDue(last, now, interval, power.isPowerSaveMode, SAVER_MAX_AGE_MS)

        /**
         * Average foreground minutes a day per package over the last week (screen time), read with
         * one aggregate query at most hourly. Empty without usage access.
         * Usage access is a special AppOps grant checked by [hasAccess], rather than a runtime permission.
         */
        @SuppressLint("MissingPermission")
        suspend fun dailyMinutes(): Map<String, Double> {
            if (!hasAccess()) return emptyMap()
            val now = System.currentTimeMillis()
            if (!due(minutesAt, now, MINUTES_INTERVAL_MS)) return minutesCache
            return withContext(Dispatchers.IO) {
                val usm = context.getSystemService(UsageStatsManager::class.java)
                val stats =
                    runCatching { usm.queryAndAggregateUsageStats(now - TimeUnit.DAYS.toMillis(WEEK_DAYS), now) }
                        .getOrNull()
                        .orEmpty()
                minutesCache =
                    stats
                        .filterValues { it.totalTimeInForeground > 0 }
                        .mapValues { (_, u) -> u.totalTimeInForeground / MS_PER_MINUTE / WEEK_DAYS }
                minutesAt = now
                minutesCache
            }
        }

        fun hasAccess(): Boolean {
            val ops = context.getSystemService(AppOpsManager::class.java)
            return ops.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            ) ==
                AppOpsManager.MODE_ALLOWED
        }

        fun accessIntent(): Intent =
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).setData(Uri.fromParts("package", context.packageName, null))

        /**
         * Imports events since the last import. Runs on home visits, but at most every
         * [IMPORT_INTERVAL_MS] (and rarely in Battery Saver); [force] is for the nightly job.
         */
        suspend fun importIncremental(force: Boolean = false) {
            if (!hasAccess()) return
            mutex.withLock {
                withContext(Dispatchers.IO) {
                    val now = System.currentTimeMillis()
                    val stored = state.current().lastUsageImport
                    if (!force && stored != 0L && !due(stored, now, IMPORT_INTERVAL_MS)) return@withContext
                    // A clock set back leaves the last import in the future: carry on from now.
                    val last = stored.coerceAtMost(now)
                    val since = maxOf(last, now - LearningLimits.LAUNCH_KEEP_MS)
                    val events = readResumes(since, now)
                    // Personal profile only: work and private apps never enter the log this way.
                    val byPackage =
                        apps.apps.value
                            .filter { !it.isWorkProfile && !it.isPrivate }
                            .groupBy { it.key.packageName }
                            .mapValues {
                                it.value
                                    .first()
                                    .key
                                    .flatten()
                            }
                    val packageOf = byPackage.entries.associate { (pkg, key) -> key to pkg }
                    val blinkLogged =
                        launches
                            .statsSince(since - MERGE_MS)
                            .filter { it.source != LaunchSource.Usage.name }
                            .mapNotNull { row -> packageOf[row.appKey]?.let { UsageLaunch(it, row.timestamp) } }
                    val sessions = UsageSessions.collapse(events, { it in byPackage }, context.packageName, blinkLogged)
                    if (sessions.isNotEmpty()) {
                        launches.insertAll(
                            sessions.map {
                                LaunchEventEntity(
                                    appKey = byPackage.getValue(it.packageName),
                                    source = LaunchSource.Usage.name,
                                    timestamp = it.timestamp,
                                    timeToLaunchMs = null,
                                )
                            },
                        )
                    }
                    state.update { it.copy(lastUsageImport = now) }
                }
            }
        }

        /** Only called after [hasAccess]: usage access is a special app-op, not a runtime permission. */
        @SuppressLint("MissingPermission")
        private fun readResumes(
            from: Long,
            to: Long,
        ): List<ResumeEvent> {
            val usm = context.getSystemService(UsageStatsManager::class.java)
            val events = runCatching { usm.queryEvents(from, to) }.getOrNull() ?: return emptyList()
            val out = ArrayDeque<ResumeEvent>()
            val e = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(e)
                if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED) {
                    if (out.size >= LearningLimits.MAX_LAUNCH_ROWS * 2) out.removeFirst()
                    out.addLast(ResumeEvent(e.packageName, e.timeStamp))
                }
            }
            return out.toList()
        }

        private companion object {
            const val MERGE_MS = 2_000L
            const val WEEK_DAYS = 7L
            const val MS_PER_MINUTE = 60_000.0
            val IMPORT_INTERVAL_MS = TimeUnit.MINUTES.toMillis(5)
            val MINUTES_INTERVAL_MS = TimeUnit.HOURS.toMillis(1)
            val SAVER_MAX_AGE_MS = TimeUnit.HOURS.toMillis(6)
        }
    }

/**
 * Whether data refreshed at [last] should be read again at [now]: at most every [interval], and
 * in Battery Saver only past [saverMaxAge]. A [last] in the future (the clock was set back) is
 * due at once; otherwise nothing would refresh until the clock caught up, possibly for days.
 */
internal fun refreshDue(
    last: Long,
    now: Long,
    interval: Long,
    powerSave: Boolean,
    saverMaxAge: Long,
): Boolean {
    val age = now - last
    if (age < 0) return true
    if (age < interval) return false
    return !powerSave || age > saverMaxAge
}
