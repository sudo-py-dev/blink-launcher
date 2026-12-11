package com.blink.launcher.core.data.training

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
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
 * hit@5 on the last 7 days does not drop. Prune bounded learning data before fitting; reclaim
 * physical database space only when enough pages are free.
 */
@HiltWorker
class TrainingWorker
    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted params: WorkerParameters,
        private val usage: UsageImporter,
        private val log: LaunchLogRepository,
        private val maintenance: LearningMaintenance,
        private val state: AppStateRepository,
    ) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            maintenance.prune()
            usage.importIncremental(force = true)
            val history = log.history()
            val lastFit = state.current().lastFitAt
            if (history.none { it.timestamp > lastFit }) {
                maintenance.compactIfUseful()
                return Result.success()
            }
            // Fitting is plain CPU work that coroutine cancellation cannot interrupt: when the
            // constraints end (unplugged, phone in use) it stops at the next step instead of
            // running to the end on battery.
            val outcome = Training.fitGated(history, state.weights.first(), stopped = { isStopped })
            if (isStopped) return Result.retry()
            state.update {
                it.copy(
                    weights = outcome.weights.toArray().toList(),
                    lastFitAt = System.currentTimeMillis(),
                    lastFitAccepted = outcome.accepted,
                    lastHitAt5Before = outcome.before.hitAt5,
                    lastHitAt5After = outcome.after.hitAt5,
                )
            }
            maintenance.compactIfUseful()
            return Result.success()
        }

        companion object {
            private const val NAME = "blink-nightly-fit"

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
