package com.blink.launcher.core.data.launch

import com.blink.launcher.core.data.db.LaunchEventDao
import com.blink.launcher.core.data.db.LaunchEventEntity
import com.blink.launcher.core.data.db.QueryChoiceDao
import com.blink.launcher.core.model.AppKey
import com.blink.launcher.core.model.LaunchSource
import com.blink.launcher.core.model.LearningLimits
import com.blink.launcher.core.prediction.LaunchContext
import com.blink.launcher.core.prediction.LaunchRecord
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LaunchLogRepository
    @Inject
    constructor(
        private val launches: LaunchEventDao,
        private val choices: QueryChoiceDao,
    ) {
        /**
         * Launches per app (flattened [AppKey]) over the last 28 days. The window starts from the
         * time of each collection, not of this call: a launcher's screens live for weeks.
         */
        fun recentLaunchCounts(): Flow<Map<String, Int>> =
            flow {
                val since = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(FREQUENCY_WINDOW_DAYS)
                emitAll(launches.countsSince(since))
            }.map { rows -> rows.associate { it.appKey to it.count } }

        /** The last 28 days of launches, oldest first: the prediction engine's training data. */
        suspend fun history(): List<LaunchRecord> {
            val since = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(FREQUENCY_WINDOW_DAYS)
            return launches.historySince(since).map {
                LaunchRecord(it.appKey, it.timestamp, LaunchContext(it.headset, it.charging))
            }
        }

        /** typed query → (flattened app key → times chosen). */
        fun learnedChoices(): Flow<Map<String, Map<String, Int>>> =
            choices.all().map { rows ->
                val now = System.currentTimeMillis()
                rows.groupBy { it.typed }.mapValues { (_, picks) ->
                    picks.associate { it.appKey to LearningLimits.evidence(it.count, it.lastUsed, now) }.filterValues { it > 0 }
                }
            }

        suspend fun recordContactChoice(
            normalizedQuery: String,
            lookupKey: String,
        ) {
            if (normalizedQuery.isNotEmpty()) choices.increment(normalizedQuery, "c:$lookupKey", System.currentTimeMillis())
        }

        /** [normalizedQuery] is the search text already folded by the search normalizer, if launched from search. */
        suspend fun record(
            key: AppKey,
            source: LaunchSource,
            timeToLaunchMs: Long?,
            normalizedQuery: String?,
            context: LaunchContext = LaunchContext(),
        ) = recordId(key.flatten(), source, timeToLaunchMs, normalizedQuery, context)

        /** [id] is a flattened AppKey or "s:" + a flattened ShortcutKey. */
        suspend fun recordId(
            id: String,
            source: LaunchSource,
            timeToLaunchMs: Long?,
            normalizedQuery: String?,
            context: LaunchContext,
        ) {
            val now = System.currentTimeMillis()
            launches.insert(
                LaunchEventEntity(
                    appKey = id,
                    source = source.name,
                    timestamp = now,
                    timeToLaunchMs = timeToLaunchMs,
                    headset = context.headset,
                    charging = context.charging,
                ),
            )
            if (!normalizedQuery.isNullOrEmpty()) choices.increment(normalizedQuery, id, now)
        }

        private companion object {
            const val FREQUENCY_WINDOW_DAYS = 28L
        }
    }
