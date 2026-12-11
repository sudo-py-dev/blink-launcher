package com.blink.launcher.feature.launcher.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.blink.launcher.core.data.apps.AppOverridesRepository
import com.blink.launcher.core.data.apps.AppsRepository
import com.blink.launcher.core.data.apps.IconCache
import com.blink.launcher.core.data.backup.BackupRepository
import com.blink.launcher.core.data.contacts.ContactsRepository
import com.blink.launcher.core.data.dock.DockRepository
import com.blink.launcher.core.data.dots.NotificationDotsRepository
import com.blink.launcher.core.data.iconpack.IconPack
import com.blink.launcher.core.data.iconpack.IconPackRepository
import com.blink.launcher.core.data.launch.LaunchLogRepository
import com.blink.launcher.core.data.settings.BlinkSettings
import com.blink.launcher.core.data.settings.SettingsRepository
import com.blink.launcher.core.data.slots.ArcSlotsRepository
import com.blink.launcher.core.data.stats.StatsRepository
import com.blink.launcher.core.data.stats.StatsSummary
import com.blink.launcher.core.data.system.HomeRoleRepository
import com.blink.launcher.core.data.usage.UsageImporter
import com.blink.launcher.core.data.workspace.WorkspaceRepository
import com.blink.launcher.core.model.App
import com.blink.launcher.core.model.DrawerLayout
import com.blink.launcher.core.model.GridPreset
import com.blink.launcher.core.model.IconLook
import com.blink.launcher.core.model.SlotTarget
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One row of Settings → Launch → What Blink learned. */
@Immutable
data class LearnedApp(
    val app: App,
    val launches: Int,
    val neverSuggest: Boolean,
    /** Arc slot (0-based) this app is pinned to, or null. */
    val pinnedSlot: Int?,
)

/** Settings, onboarding and the app shell's theme all read from here. */
@HiltViewModel
class SettingsViewModel
    @Inject
    constructor(
        private val settings: SettingsRepository,
        private val workspace: WorkspaceRepository,
        private val overrides: AppOverridesRepository,
        private val contacts: ContactsRepository,
        private val dots: NotificationDotsRepository,
        private val homeRole: HomeRoleRepository,
        private val iconPacks: IconPackRepository,
        private val usage: UsageImporter,
        private val backup: BackupRepository,
        private val stats: StatsRepository,
        /** App-wide icon renderer: Settings, onboarding and dialogs draw real icons too. */
        val icons: IconCache,
        private val arcSlots: ArcSlotsRepository,
        log: LaunchLogRepository,
        dock: DockRepository,
        apps: AppsRepository,
    ) : ViewModel() {
        private val previewApps =
            combine(dock.dock, apps.apps) { d, all -> (d + all).distinctBy { it.key } }
                .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

        /** Dock apps as practice targets for the onboarding try. */
        val practiceSlots: StateFlow<ImmutableList<SlotTarget>> =
            dock.dock
                .map { list -> list.map { SlotTarget.AppTarget(it) }.toImmutableList() }
                .stateIn(viewModelScope, SharingStarted.Eagerly, persistentListOf())

        suspend fun installedIconPacks(): List<IconPack> =
            kotlinx.coroutines.withContext(Dispatchers.IO) {
                com.blink.launcher.core.data.system
                    .systemCall(emptyList()) { iconPacks.installed() }
            }

        /** Four dock apps drawn in [look] (or [pack]), for the icon style picker. */
        suspend fun iconPreviews(
            look: IconLook,
            pack: String?,
            sizePx: Int,
        ): List<ImageBitmap> = previewApps.value.take(PREVIEW_COUNT).mapNotNull { icons.preview(it.key, sizePx, look, pack) }

        /** Google Play's icon pack search; Blink itself never goes online. */
        fun findIconPacksIntent(): Intent =
            Intent(Intent.ACTION_VIEW, "market://search?q=icon%20pack&c=apps".toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        fun usageAccessGranted(): Boolean = usage.hasAccess()

        fun usageAccessIntent(): Intent = usage.accessIntent()

        suspend fun stats(): StatsSummary = stats.summary()

        suspend fun exportBackup(uri: Uri): Boolean = backup.export(uri)

        suspend fun importBackup(uri: Uri): Boolean = backup.import(uri)

        /** Null until the first read, so the shell does not flash onboarding. */
        val state: StateFlow<BlinkSettings?> = settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

        val hiddenApps: StateFlow<ImmutableList<App>> =
            combine(
                apps.allApps,
                apps.hiddenKeys,
            ) { all, hidden -> all.filter { it.key.flatten() in hidden }.toImmutableList() }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), persistentListOf())

        /** What the ranker knows per app (28-day launches), plus pins and "never suggest", most-used first. */
        val learnedApps: StateFlow<ImmutableList<LearnedApp>> =
            combine(apps.apps, log.recentLaunchCounts(), overrides.overrides, overrides.pins) { list, counts, over, pins ->
                val slotOf = pins.entries.associate { (slot, id) -> id to slot }
                list
                    .mapNotNull { app ->
                        val id = app.key.flatten()
                        val launches = counts[id] ?: 0
                        val never = over[id]?.neverSuggest == true
                        val pinned = slotOf[id]
                        if (launches == 0 && !never && pinned == null) null else LearnedApp(app, launches, never, pinned)
                    }.sortedByDescending { it.launches }
                    .toImmutableList()
            }.flowOn(Dispatchers.Default)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), persistentListOf())

        fun setNeverSuggest(
            app: App,
            never: Boolean,
        ) {
            viewModelScope.launch {
                overrides.setNeverSuggest(app.key, never)
                arcSlots.recompute()
            }
        }

        fun unpin(entry: LearnedApp) {
            val slot = entry.pinnedSlot ?: return
            viewModelScope.launch {
                overrides.togglePin(slot, entry.app.key.flatten(), currentlyPinned = true)
                arcSlots.recompute()
            }
        }

        fun update(change: (BlinkSettings) -> BlinkSettings) {
            viewModelScope.launch { settings.update(change) }
        }

        fun setGrid(preset: GridPreset) {
            viewModelScope.launch {
                settings.update { it.copy(gridPreset = preset) }
                workspace.reflow(preset)
            }
        }

        fun unhide(app: App) {
            viewModelScope.launch { overrides.setHidden(app.key, false) }
        }

        fun resetLearning() {
            viewModelScope.launch { overrides.resetLearning() }
        }

        fun onContactsPermissionResult() = contacts.onPermissionChanged()

        fun dotsAccessGranted(): Boolean = dots.isAccessGranted()

        fun dotsAccessIntent(): Intent = dots.accessSettingsIntent()

        fun isDefaultHome(): Boolean = homeRole.isDefaultHome()

        fun requestDefaultHomeIntent(): Intent? = homeRole.requestDefaultHomeIntent()

        fun isDefaultAssistant(): Boolean = homeRole.isDefaultAssistant()

        fun assistantSettingsIntents(): List<Intent> = homeRole.assistantSettingsIntents()

        fun completeOnboarding(
            preset: GridPreset,
            drawerLayout: DrawerLayout = DrawerLayout.List,
            keyboardOnOpen: Boolean = true,
            drawerSuggestions: Boolean = true,
        ) {
            viewModelScope.launch {
                settings.update {
                    it.copy(
                        gridPreset = preset,
                        drawerLayout = drawerLayout,
                        keyboardOnOpen = keyboardOnOpen,
                        drawerSuggestions = drawerSuggestions,
                        onboardingDone = true,
                    )
                }
                workspace.reflow(preset)
            }
        }

        private companion object {
            const val STOP_MS = 5_000L
            const val PREVIEW_COUNT = 4
        }
    }
