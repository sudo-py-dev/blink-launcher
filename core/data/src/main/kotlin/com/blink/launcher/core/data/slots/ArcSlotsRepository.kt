package com.blink.launcher.core.data.slots

import com.blink.launcher.core.data.apps.AppOverridesRepository
import com.blink.launcher.core.data.apps.AppsRepository
import com.blink.launcher.core.data.context.ContextRepository
import com.blink.launcher.core.data.di.ApplicationScope
import com.blink.launcher.core.data.dock.DockRepository
import com.blink.launcher.core.data.launch.LaunchLogRepository
import com.blink.launcher.core.data.shortcuts.ShortcutsRepository
import com.blink.launcher.core.data.state.AppStateRepository
import com.blink.launcher.core.data.usage.UsageImporter
import com.blink.launcher.core.model.SlotTarget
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
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

data class ArcSlots(
    val items: ImmutableList<SlotTarget> = persistentListOf(),
    /** Positions (indexes into [items]) that are pinned. */
    val pinned: ImmutableSet<Int> = persistentSetOf(),
)

/**
 * The 5 targets on the Blink arc, slot 0 easiest to reach. Candidates are apps first; shortcuts
 * you have launched at least [MIN_SHORTCUT_LAUNCHES] times compete for the same 5 slots.
 * Recomputed on home ON_RESUME and on context change, never while the arc is visible (the arc
 * snapshots its slots when it opens), off the main thread. Until 20 launches are logged the arc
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
        private val shortcuts: ShortcutsRepository,
        private val usage: UsageImporter,
        private val contextSignals: ContextRepository,
        private val state: AppStateRepository,
        @ApplicationScope private val scope: CoroutineScope,
    ) {
        private val assigner = SlotAssigner()
        private val mutex = Mutex()
        private val _slots = MutableStateFlow(ArcSlots())
        val slots: StateFlow<ArcSlots> = _slots.asStateFlow()

        init {
            scope.launch { contextSignals.current.drop(1).collect { recompute() } }
        }

        fun recompute() {
            scope.launch {
                mutex.withLock {
                    val all =
                        withTimeoutOrNull(APPS_TIMEOUT_MS) { apps.apps.first { it.isNotEmpty() } } ?: return@withLock
                    runCatching { usage.importIncremental() }
                    val targets = LinkedHashMap<String, SlotTarget>()
                    all.filter { !it.isPrivate }.forEach { targets[it.key.flatten()] = SlotTarget.AppTarget(it) }
                    val history = log.history()
                    val shortcutCounts =
                        history
                            .filter {
                                it.appId.startsWith(
                                    "s:",
                                )
                            }.groupingBy { it.appId }
                            .eachCount()
                    shortcuts.all.value
                        .map { SlotTarget.ShortcutTarget(it) }
                        .filter { (shortcutCounts[it.id] ?: 0) >= MIN_SHORTCUT_LAUNCHES }
                        .forEach { targets[it.id] = it }

                    val over = overrides.overrides.first()
                    val never =
                        over.values
                            .filter { it.neverSuggest }
                            .map { it.appKey }
                            .toSet()
                    val pins = overrides.pins.first().filterValues { it in targets && it !in never }
                    val known = history.filter { it.appId in targets }
                    val picks: List<String?> =
                        if (known.size < MIN_LAUNCHES) {
                            val mostUsed =
                                known
                                    .groupingBy { it.appId }
                                    .eachCount()
                                    .entries
                                    .sortedByDescending { it.value }
                                    .map { it.key }
                            val fill =
                                (dock.dock.first().map { it.key.flatten() } + mostUsed).distinct().filter {
                                    it !in
                                        never &&
                                        it !in pins.values
                                }
                            val iterator = fill.iterator()
                            (0 until SLOT_COUNT).map { i ->
                                pins[i] ?: if (iterator.hasNext()) iterator.next() else null
                            }
                        } else {
                            val predictor = Predictor(state.weights.first())
                            val probabilities =
                                predictor.probabilities(
                                    known,
                                    targets.keys,
                                    System.currentTimeMillis(),
                                    contextSignals.read(),
                                )
                            assigner.update(probabilities, pinned = pins, excluded = never)
                        }
                    val shown = picks.mapIndexedNotNull { i, id -> id?.let(targets::get)?.let { i to it } }
                    _slots.value =
                        ArcSlots(
                            items = shown.map { it.second }.toImmutableList(),
                            pinned =
                                shown
                                    .mapIndexedNotNull {
                                        position,
                                        (slot, _),
                                        ->
                                        position.takeIf { slot in pins }
                                    }.toImmutableSet(),
                        )
                }
            }
        }

        private companion object {
            const val MIN_LAUNCHES = 20
            const val MIN_SHORTCUT_LAUNCHES = 3
            const val APPS_TIMEOUT_MS = 5_000L
        }
    }
