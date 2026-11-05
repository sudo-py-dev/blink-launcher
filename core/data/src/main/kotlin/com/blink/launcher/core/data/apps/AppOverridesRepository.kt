package com.blink.launcher.core.data.apps

import com.blink.launcher.core.data.db.AppOverrideEntity
import com.blink.launcher.core.data.db.LaunchEventDao
import com.blink.launcher.core.data.db.OverrideDao
import com.blink.launcher.core.data.db.QueryChoiceDao
import com.blink.launcher.core.data.db.SlotPinEntity
import com.blink.launcher.core.model.AppKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Hide, rename, never-suggest and arc pins: what the user decided per app. */
@Singleton
class AppOverridesRepository
    @Inject
    constructor(
        private val dao: OverrideDao,
        private val launches: LaunchEventDao,
        private val choices: QueryChoiceDao,
    ) {
        val overrides: Flow<Map<String, AppOverrideEntity>> =
            dao.observeOverrides().map { rows ->
                rows.associateBy { it.appKey }
            }

        /** slot index → flattened app key. */
        val pins: Flow<Map<Int, String>> = dao.observePins().map { rows -> rows.associate { it.slot to it.appKey } }

        suspend fun setHidden(
            key: AppKey,
            hidden: Boolean,
        ) = edit(key) { it.copy(hidden = hidden) }

        /** Blank [label] restores the app's own name. */
        suspend fun rename(
            key: AppKey,
            label: String?,
        ) = edit(key) { it.copy(customLabel = label?.trim()?.takeIf(String::isNotEmpty)) }

        suspend fun setNeverSuggest(
            key: AppKey,
            never: Boolean,
        ) {
            edit(key) { it.copy(neverSuggest = never) }
            if (never) dao.unpin(-1, key.flatten())
        }

        /** [id] is a slot target id (app or shortcut). */
        suspend fun togglePin(
            slot: Int,
            id: String,
            currentlyPinned: Boolean,
        ) {
            dao.unpin(slot, id)
            if (!currentlyPinned) dao.pin(SlotPinEntity(slot, id))
        }

        /** "Reset learning" in Settings → Launch: forget launches and search picks. */
        suspend fun resetLearning() {
            launches.clear()
            choices.clear()
        }

        private suspend fun edit(
            key: AppKey,
            change: (AppOverrideEntity) -> AppOverrideEntity,
        ) {
            val current = dao.get(key.flatten()) ?: AppOverrideEntity(key.flatten())
            dao.upsert(change(current))
        }
    }
