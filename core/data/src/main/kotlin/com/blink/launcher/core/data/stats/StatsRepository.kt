package com.blink.launcher.core.data.stats

import com.blink.launcher.core.data.db.LaunchEventDao
import com.blink.launcher.core.data.launch.LaunchLogRepository
import com.blink.launcher.core.data.state.AppStateRepository
import com.blink.launcher.core.model.LaunchSource
import com.blink.launcher.core.prediction.ReplayResult
import com.blink.launcher.core.prediction.Training
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class SourceStats(
    val source: LaunchSource,
    val launches: Int,
    val medianMs: Long?,
    val p95Ms: Long?,
)

/** The private stats screen: time-to-launch (the north-star metric), slot hit rate and churn. */
data class StatsSummary(
    val days: Int,
    val launches: Int,
    val medianMs: Long?,
    val p95Ms: Long?,
    val perSource: List<SourceStats>,
    val replay: ReplayResult,
    val lastFitAt: Long,
    val lastFitAccepted: Boolean,
)

@Singleton
class StatsRepository
    @Inject
    constructor(
        private val launches: LaunchEventDao,
        private val log: LaunchLogRepository,
        private val state: AppStateRepository,
    ) {
        suspend fun summary(days: Int = WINDOW_DAYS): StatsSummary =
            withContext(Dispatchers.Default) {
                val since = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(days.toLong())
                val rows = launches.statsSince(since).filter { it.source != LaunchSource.Usage.name }
                val timed = rows.mapNotNull { it.timeToLaunchMs }
                val perSource =
                    rows
                        .groupBy { it.source }
                        .mapNotNull { (source, list) ->
                            val s = runCatching { LaunchSource.valueOf(source) }.getOrNull() ?: return@mapNotNull null
                            val t = list.mapNotNull { it.timeToLaunchMs }
                            SourceStats(s, list.size, percentile(t, MEDIAN), percentile(t, P95))
                        }.sortedByDescending { it.launches }
                val app = state.current()
                StatsSummary(
                    days = days,
                    launches = rows.size,
                    medianMs = percentile(timed, MEDIAN),
                    p95Ms = percentile(timed, P95),
                    perSource = perSource,
                    replay = Training.replay(log.history(), state.weights.first()),
                    lastFitAt = app.lastFitAt,
                    lastFitAccepted = app.lastFitAccepted,
                )
            }

        private companion object {
            const val WINDOW_DAYS = 7
            const val MEDIAN = 0.5
            const val P95 = 0.95
        }
    }

internal fun percentile(
    values: List<Long>,
    q: Double,
): Long? {
    if (values.isEmpty()) return null
    val sorted = values.sorted()
    return sorted[((sorted.size - 1) * q).toInt()]
}
