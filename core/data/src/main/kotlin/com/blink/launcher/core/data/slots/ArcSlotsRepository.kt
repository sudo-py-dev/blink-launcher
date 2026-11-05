package com.blink.launcher.core.data.slots

import com.blink.launcher.core.data.apps.AppOverridesRepository
import com.blink.launcher.core.data.apps.AppsRepository
import com.blink.launcher.core.data.di.ApplicationScope
import com.blink.launcher.core.data.dock.DockRepository
import com.blink.launcher.core.data.launch.LaunchLogRepository
import com.blink.launcher.core.model.App
import com.blink.launcher.core.prediction.Predictor
import com.blink.launcher.core.prediction.SLOT_COUNT
import com.blink.launcher.core.prediction.SlotAssigner
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

data class ArcSlots(
    val apps: ImmutableList<App> = persistentListOf(),
    /** Slot indexes that are pinned. */
    val pinned: ImmutableSet<Int> = persistentSetOf(),
)

/**
 * The 5 apps on the Blink arc, slot 0 easiest to reach. Recomputed only when home is shown
 * (never while the arc is visible), off the main thread. Until 20 launches are logged the arc
 * shows dock apps and the most-used apps, so week 1 does not feel random.
 */
@Singleton
class ArcSlotsRepository
    @Inject
    constructor(
        private val apps: AppsRepository,
        private val log: LaunchLogRepository,
        private val dock: DockRepository,
        private val overrides: AppOverridesRepository,
        @ApplicationScope private val scope: CoroutineScope,
    ) {
        private val predictor = Predictor()
        private val assigner = SlotAssigner()
        private val mutex = Mutex()
        private val _slots = MutableStateFlow(ArcSlots())
        val slots: StateFlow<ArcSlots> = _slots.asStateFlow()

        fun recompute() {
            scope.launch {
                mutex.withLock {
                    val all = withTimeoutOrNull(APPS_TIMEOUT_MS) { apps.apps.first { it.isNotEmpty() } } ?: return@withLock
                    val byId = all.associateBy { it.key.flatten() }
                    val over = overrides.overrides.first()
                    val never = over.values.filter { it.neverSuggest }.map { it.appKey }.toSet()
                    val pins = overrides.pins.first().filterValues { it in byId && it !in never }
                    val history = log.history().filter { it.appId in byId }
                    val picks: List<String?> =
                        if (history.size < MIN_LAUNCHES) {
                            val mostUsed = history.groupingBy { it.appId }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
                            val fill = (dock.dock.first().map { it.key.flatten() } + mostUsed).distinct().filter { it !in never && it !in pins.values }
                            val iterator = fill.iterator()
                            (0 until SLOT_COUNT).map { i -> pins[i] ?: if (iterator.hasNext()) iterator.next() else null }
                        } else {
                            val probabilities = predictor.probabilities(history, byId.keys, System.currentTimeMillis())
                            assigner.update(probabilities, pinned = pins, excluded = never)
                        }
                    val slotApps = picks.mapIndexedNotNull { i, id -> id?.let(byId::get)?.let { i to it } }
                    _slots.value =
                        ArcSlots(
                            apps = slotApps.map { it.second }.toImmutableList(),
                            pinned = slotApps.mapIndexedNotNull { shown, (slot, _) -> shown.takeIf { slot in pins } }.toImmutableSet(),
                        )
                }
            }
        }

        private companion object {
            const val MIN_LAUNCHES = 20
            const val APPS_TIMEOUT_MS = 5_000L
        }
    }
