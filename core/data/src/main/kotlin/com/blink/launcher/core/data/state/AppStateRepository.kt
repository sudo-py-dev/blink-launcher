package com.blink.launcher.core.data.state

import androidx.datastore.core.DataStore
import com.blink.launcher.core.prediction.Weights
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import javax.inject.Inject
import javax.inject.Singleton

/** What Blink tracks about itself (not settings): model weights, import and fit bookkeeping, hints. */
@Serializable
data class AppState(
    val weights: List<Double>? = null,
    val lastUsageImport: Long = 0,
    val lastFitAt: Long = 0,
    val lastFitAccepted: Boolean = false,
    val lastHitAt5Before: Double = 0.0,
    val lastHitAt5After: Double = 0.0,
    val firstRunAt: Long = 0,
    val arcUsed: Boolean = false,
    val usageReasked: Boolean = false,
)

@Singleton
class AppStateRepository
    @Inject
    constructor(
        private val store: DataStore<AppState>,
    ) {
        val state: Flow<AppState> = store.data

        val weights: Flow<Weights> =
            store.data.map { s ->
                s.weights?.takeIf { it.size == Weights.SIZE }?.let { Weights.of(it.toDoubleArray()) }
                    ?: Weights()
            }

        suspend fun current(): AppState = store.data.first()

        suspend fun update(change: (AppState) -> AppState) {
            store.updateData(change)
        }

        /** Stamps the first run once, for the time-limited hints. */
        suspend fun ensureFirstRun(now: Long) = update { if (it.firstRunAt == 0L) it.copy(firstRunAt = now) else it }
    }
