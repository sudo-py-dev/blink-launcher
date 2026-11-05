package com.blink.launcher.core.data.usage

import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Process
import android.provider.Settings
import com.blink.launcher.core.data.apps.AppsRepository
import com.blink.launcher.core.data.db.LaunchEventDao
import com.blink.launcher.core.data.db.LaunchEventEntity
import com.blink.launcher.core.data.state.AppStateRepository
import com.blink.launcher.core.model.LaunchSource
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

        fun hasAccess(): Boolean {
            val ops = context.getSystemService(AppOpsManager::class.java)
            return ops.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            ) ==
                AppOpsManager.MODE_ALLOWED
        }

        fun accessIntent(): Intent =
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).setData(Uri.fromParts("package", context.packageName, null))

        /** Imports events since the last import. Cheap enough to run on every home visit. */
        suspend fun importIncremental() {
            if (!hasAccess()) return
            mutex.withLock {
                withContext(Dispatchers.IO) {
                    val now = System.currentTimeMillis()
                    val last = state.current().lastUsageImport
                    val since = if (last == 0L) now - TimeUnit.DAYS.toMillis(HISTORY_DAYS) else last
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
                    val blinkLogged =
                        launches
                            .statsSince(
                                since - MERGE_MS,
                            ).filter { it.source != LaunchSource.Usage.name }
                            .mapNotNull { row ->
                                byPackage.entries.firstOrNull { it.value == row.appKey }?.key?.let {
                                    UsageLaunch(
                                        it,
                                        row.timestamp,
                                    )
                                }
                            }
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
            val out = ArrayList<ResumeEvent>()
            val e = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(e)
                if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED) out += ResumeEvent(e.packageName, e.timeStamp)
            }
            return out
        }

        private companion object {
            const val HISTORY_DAYS = 28L
            const val MERGE_MS = 2_000L
        }
    }
