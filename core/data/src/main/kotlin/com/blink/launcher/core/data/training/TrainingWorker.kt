package com.blink.launcher.core.data.training

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.blink.launcher.core.data.db.LaunchEventDao
import com.blink.launcher.core.data.launch.LaunchLogRepository
import com.blink.launcher.core.data.state.AppStateRepository
import com.blink.launcher.core.data.usage.UsageImporter
import com.blink.launcher.core.prediction.Training
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * Nightly, while charging and idle: import usage, fit new weights, keep them only if replay
 * hit@5 on the last 7 days does not drop, and prune launches older than 90 days.
 */
@HiltWorker
class TrainingWorker
    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted params: WorkerParameters,
        private val usage: UsageImporter,
        private val log: LaunchLogRepository,
        private val launches: LaunchEventDao,
        private val state: AppStateRepository,
    ) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            usage.importIncremental(force = true)
            val history = log.history()
            val outcome = Training.fitGated(history, state.weights.first())
            state.update {
                it.copy(
                    weights = outcome.weights.toArray().toList(),
                    lastFitAt = System.currentTimeMillis(),
                    lastFitAccepted = outcome.accepted,
                    lastHitAt5Before = outcome.before.hitAt5,
                    lastHitAt5After = outcome.after.hitAt5,
                )
            }
            launches.deleteOlderThan(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(KEEP_DAYS))
            return Result.success()
        }

        companion object {
            private const val NAME = "blink-nightly-fit"
            private const val KEEP_DAYS = 90L

            fun schedule(context: Context) {
                val request =
                    PeriodicWorkRequestBuilder<TrainingWorker>(1, TimeUnit.DAYS)
                        .setConstraints(
                            Constraints
                                .Builder()
                                .setRequiresCharging(true)
                                .setRequiresDeviceIdle(true)
                                .setRequiresBatteryNotLow(true)
                                .build(),
                        ).build()
                WorkManager
                    .getInstance(
                        context,
                    ).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
            }
        }
    }
