package com.blink.launcher.feature.launcher.drawer

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.blink.launcher.core.data.apps.AppOverridesRepository
import com.blink.launcher.core.data.apps.AppsRepository
import com.blink.launcher.core.data.contacts.ContactsRepository
import com.blink.launcher.core.data.dock.DockRepository
import com.blink.launcher.core.data.launch.LaunchLogRepository
import com.blink.launcher.core.data.launch.LaunchOrigin
import com.blink.launcher.core.data.launch.LaunchUseCase
import com.blink.launcher.core.data.settings.SettingsRepository
import com.blink.launcher.core.data.settingslinks.SettingsLink
import com.blink.launcher.core.data.settingslinks.SettingsLinks
import com.blink.launcher.core.data.shortcuts.ShortcutsRepository
import com.blink.launcher.core.data.slots.ArcSlotsRepository
import com.blink.launcher.core.data.workspace.WorkspaceRepository
import com.blink.launcher.core.model.App
import com.blink.launcher.core.model.AppKey
import com.blink.launcher.core.model.AppShortcut
import com.blink.launcher.core.model.AppsGrid
import com.blink.launcher.core.model.AutoOpen
import com.blink.launcher.core.model.Contact
import com.blink.launcher.core.model.ContactAction
import com.blink.launcher.core.model.DrawerLayout
import com.blink.launcher.core.model.LaunchSource
import com.blink.launcher.core.model.Messenger
import com.blink.launcher.core.model.MessengerHandle
import com.blink.launcher.core.model.ProfileState
import com.blink.launcher.core.model.ScriptIndex
import com.blink.launcher.core.model.SlotTarget
import com.blink.launcher.core.prediction.search.AppVocabulary
import com.blink.launcher.core.prediction.search.SearchItem
import com.blink.launcher.core.prediction.search.SearchLearning
import com.blink.launcher.core.prediction.search.SearchMatcher
import com.blink.launcher.core.prediction.search.TextNormalizer
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.ln

@Immutable
data class DrawerSection(
    val index: ScriptIndex,
    val apps: ImmutableList<App>,
)

/** One row in search results. */
sealed interface SearchResult {
    data class AppResult(
        val app: App,
    ) : SearchResult

    data class ShortcutResult(
        val shortcut: AppShortcut,
        val appLabel: String,
    ) : SearchResult

    data class CallNumber(
        val number: String,
    ) : SearchResult

    data class SettingResult(
        val link: SettingsLink,
    ) : SearchResult
}

@Immutable
data class WorkProfileUi(
    val serial: Long,
    val paused: Boolean,
)

@Immutable
data class DrawerUiState(
    val query: String = "",
    /** Best match first. Empty when the query is blank. */
    val results: ImmutableList<SearchResult> = persistentListOf(),
    val sections: ImmutableList<DrawerSection> = persistentListOf(),
    val workSections: ImmutableList<DrawerSection> = persistentListOf(),
    val work: WorkProfileUi? = null,
    val privateSections: ImmutableList<DrawerSection> = persistentListOf(),
    /** Android 15 private space; [WorkProfileUi.paused] means locked. */
    val privateSpace: WorkProfileUi? = null,
    val dockKeys: ImmutableSet<AppKey> = persistentSetOf(),
    val dockFull: Boolean = false,
    val neverSuggest: ImmutableSet<String> = persistentSetOf(),
    val lastContactActions: ImmutableMap<String, ContactAction> = persistentMapOf(),
    /** Installed messenger apps, for the contact row's messenger button icon. */
    val messengerApps: ImmutableMap<Messenger, AppKey> = persistentMapOf(),
    /** From the system contacts provider's own search, best first. */
    val contacts: ImmutableList<Contact> = persistentListOf(),
    /** Shortcuts of the best-matching app: one tap to a specific screen of it. */
    val topActions: ImmutableList<AppShortcut> = persistentListOf(),
    /** The arc's predicted targets, shown above the list and before typing. */
    val suggestions: ImmutableList<SlotTarget> = persistentListOf(),
    /** Contacts in search is on but Blink was never allowed to read contacts: offer it in results. */
    val contactsPermissionNeeded: Boolean = false,
    /** Settings → Home → App drawer: list, grid, or left/right pages, and the grid size. */
    val drawerOrder: List<String> = emptyList(),
    val layout: DrawerLayout = DrawerLayout.List,
    val grid: AppsGrid = AppsGrid.G4x6,
    val showSuggestions: Boolean = true,
    val keyboardOnOpen: Boolean = true,
)

sealed interface DrawerAction {
    data class Uninstall(
        val app: App,
    ) : DrawerAction

    data class AddShortcutToHome(
        val shortcut: AppShortcut,
    ) : DrawerAction

    data class Reorder(
        val keys: List<String>,
    ) : DrawerAction

    /** From the drawer's ⋮ menu. */
    data class SetLayout(
        val layout: DrawerLayout,
    ) : DrawerAction

    data class SetSuggestions(
        val show: Boolean,
    ) : DrawerAction

    data class SetKeyboardOnOpen(
        val on: Boolean,
    ) : DrawerAction

    data class QueryChanged(
        val text: String,
    ) : DrawerAction

    data class Launch(
        val app: App,
        val origin: LaunchOrigin?,
    ) : DrawerAction

    data class LaunchShortcut(
        val shortcut: AppShortcut,
        val origin: LaunchOrigin?,
    ) : DrawerAction

    /** Enter on the keyboard: the top result, or a web search when nothing matched. */
    data object LaunchTopResult : DrawerAction

    data class AppInfo(
        val app: App,
        val origin: LaunchOrigin?,
    ) : DrawerAction

    data class AppNotifications(
        val app: App,
    ) : DrawerAction

    data class AddToDock(
        val app: App,
    ) : DrawerAction

    data class RemoveFromDock(
        val app: App,
    ) : DrawerAction

    data class AddToHome(
        val app: App,
    ) : DrawerAction

    data class Rename(
        val app: App,
        val label: String,
    ) : DrawerAction

    data class Hide(
        val app: App,
    ) : DrawerAction

    data class SetNeverSuggest(
        val app: App,
        val never: Boolean,
    ) : DrawerAction

    data class SetWorkPaused(
        val paused: Boolean,
    ) : DrawerAction

    data class SetPrivateLocked(
        val locked: Boolean,
    ) : DrawerAction

    data class OpenSetting(
        val link: SettingsLink,
    ) : DrawerAction

    /** Tap on a contact row: repeats the last action used for that person (Call by default). */
    data class LaunchTarget(
        val target: SlotTarget,
        val origin: LaunchOrigin?,
    ) : DrawerAction

    data class ContactsPermissionResult(
        val granted: Boolean,
    ) : DrawerAction

    data object DismissContactsPrompt : DrawerAction

    data class ContactTap(
        val contact: Contact,
    ) : DrawerAction

    data class ContactCall(
        val contact: Contact,
    ) : DrawerAction

    data class ContactMessage(
        val contact: Contact,
    ) : DrawerAction

    data class ContactMessenger(
        val contact: Contact,
        val handle: MessengerHandle,
    ) : DrawerAction

    data class CallNumber(
        val number: String,
    ) : DrawerAction

    data object SearchWeb : DrawerAction

    data object SearchPlayStore : DrawerAction
}

private data class Learning(
    val counts: Map<String, Int> = emptyMap(),
    val choices: Map<String, Map<String, Int>> = emptyMap(),
)

private data class Extras(
    val dock: List<App> = emptyList(),
    val neverSuggest: Set<String> = emptySet(),
    val profiles: List<ProfileState> = emptyList(),
    val lastActions: Map<String, ContactAction> = emptyMap(),
)

private class Index(
    val matcher: SearchMatcher<SearchResult>,
)

private data class Side(
    val extras: Extras,
    val contacts: List<Contact>,
    val suggestions: List<SlotTarget>,
    val contactsPermissionNeeded: Boolean,
    val drawerOrder: List<String> = emptyList(),
    val layout: DrawerLayout = DrawerLayout.List,
    val grid: AppsGrid = AppsGrid.G4x6,
    val showSuggestions: Boolean = true,
    val keyboardOnOpen: Boolean = true,
)

/**
 * Drawer and search share one sheet and one ViewModel. The index (apps, shortcuts, contacts) is
 * rebuilt only when one of them changes and kept warm; each keystroke only runs the matcher, off
 * the main thread.
 */
@HiltViewModel
class DrawerViewModel
    @Inject
    constructor(
        private val apps: AppsRepository,
        private val log: LaunchLogRepository,
        private val shortcuts: ShortcutsRepository,
        private val contacts: ContactsRepository,
        private val dock: DockRepository,
        private val workspace: WorkspaceRepository,
        private val overrides: AppOverridesRepository,
        private val launcher: LaunchUseCase,
        private val settingsLinks: SettingsLinks,
        private val arcSlots: ArcSlotsRepository,
        private val settings: SettingsRepository,
    ) : ViewModel() {
        private val query = MutableStateFlow("")

        private val index =
            combine(apps.apps, shortcuts.all) { appList, shortcutList ->
                val labels = appList.associate { it.key to it.label }
                val items = ArrayList<SearchItem<SearchResult>>()
                appList.forEach { app ->
                    val result = SearchResult.AppResult(app)
                    items += SearchItem(result, app.key.flatten(), app.label)
                    AppVocabulary.aliases(app.key.packageName).forEach { alias ->
                        items += SearchItem(result, app.key.flatten(), alias)
                    }
                }
                shortcutList.forEach { s ->
                    val appLabel = s.appKey?.let(labels::get).orEmpty()
                    items += SearchItem(SearchResult.ShortcutResult(s, appLabel), "s:${s.key.flatten()}", s.shortLabel)
                }
                settingsLinks.all.forEach { link ->
                    val result = SearchResult.SettingResult(link)
                    items += SearchItem(result, "set:${link.id}", link.label)
                    link.keywords.forEach { items += SearchItem(result, "set:${link.id}", it) }
                }
                Index(SearchMatcher(items))
            }.flowOn(Dispatchers.Default)
                .stateIn(viewModelScope, WHILE_SHOWN, Index(SearchMatcher(emptyList())))

        /** Contact matches from the provider, re-queried as you type (debounced, latest wins). */
        @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
        private val contactResults =
            combine(query.debounce(CONTACT_DEBOUNCE_MS), contacts.permissionTick, settings.settings) { q, _, _ -> q }
                .mapLatest { q -> contacts.search(q) }
                .stateIn(viewModelScope, WHILE_SHOWN, emptyList())

        private val sections =
            apps.apps
                .map { list ->
                    Triple(
                        sectionsOf(list.filter { !it.isWorkProfile && !it.isPrivate }),
                        sectionsOf(list.filter { it.isWorkProfile }),
                        sectionsOf(list.filter { it.isPrivate }),
                    )
                }.flowOn(Dispatchers.Default)
                .stateIn(
                    viewModelScope,
                    WHILE_SHOWN,
                    Triple(persistentListOf(), persistentListOf(), persistentListOf()),
                )

        private val learning =
            combine(log.recentLaunchCounts(), log.learnedChoices(), ::Learning)
                .stateIn(viewModelScope, WHILE_SHOWN, Learning())

        private val extras =
            combine(
                dock.dock,
                overrides.overrides.map { o ->
                    o.values
                        .filter { it.neverSuggest }
                        .map { it.appKey }
                        .toSet()
                },
                apps.profiles,
                contacts.lastActions,
                ::Extras,
            ).stateIn(viewModelScope, WHILE_SHOWN, Extras())

        private val contactsPrompt =
            combine(settings.settings, contacts.permissionTick) { s, _ -> s.contactsInSearch && !contacts.hasPermission() }
                .stateIn(viewModelScope, WHILE_SHOWN, false)

        private val side =
            combine(extras, contactResults, arcSlots.slots, contactsPrompt, settings.settings) { x, c, s, prompt, st ->
                Side(x, c, s.items, prompt, st.drawerOrder, st.drawerLayout, st.appsGrid, st.drawerSuggestions, st.keyboardOnOpen)
            }.stateIn(viewModelScope, WHILE_SHOWN, Side(Extras(), emptyList(), emptyList(), false))

        val uiState: StateFlow<DrawerUiState> =
            combine(query, index, sections, learning, side) { q, idx, (personal, work, private), l, sd ->
                val x = sd.extras
                val results = search(q, idx, l)
                val top = results.firstOrNull() as? SearchResult.AppResult
                val workProfile = x.profiles.firstOrNull { it.isWork }
                val privateProfile = x.profiles.firstOrNull { it.isPrivate }
                val visible = apps.apps.value
                DrawerUiState(
                    query = q,
                    results = results,
                    contacts = if (q.isBlank()) persistentListOf() else sd.contacts.toImmutableList(),
                    topActions =
                        top?.let { t ->
                            shortcuts.all.value
                                .filter { it.appKey == t.app.key }
                                .take(MAX_ACTIONS)
                                .toImmutableList()
                        }
                            ?: persistentListOf(),
                    suggestions = sd.suggestions.toImmutableList(),
                    contactsPermissionNeeded = sd.contactsPermissionNeeded,
                    drawerOrder = sd.drawerOrder,
                    layout = sd.layout,
                    grid = sd.grid,
                    showSuggestions = sd.showSuggestions,
                    keyboardOnOpen = sd.keyboardOnOpen,
                    sections = personal,
                    workSections = work,
                    work = workProfile?.let { WorkProfileUi(it.userSerial, it.paused) },
                    privateSections = private,
                    privateSpace = privateProfile?.let { WorkProfileUi(it.userSerial, it.paused) },
                    dockKeys = x.dock.map { it.key }.toImmutableSet(),
                    dockFull = x.dock.size >= DockRepository.MAX_SLOTS,
                    neverSuggest = x.neverSuggest.toImmutableSet(),
                    lastContactActions = x.lastActions.toImmutableMap(),
                    messengerApps =
                        Messenger.entries
                            .mapNotNull { m ->
                                visible
                                    .firstOrNull {
                                        it.key.packageName == m.packageName &&
                                            !it.isWorkProfile
                                    }?.let { m to it.key }
                            }.toMap()
                            .toImmutableMap(),
                )
            }.flowOn(Dispatchers.Default)
                .stateIn(viewModelScope, WHILE_SHOWN, DrawerUiState())

        /** Called only after typing settles while the drawer is fully open. */
        suspend fun tryAutoOpen(typed: String): Boolean {
            val config = settings.settings.first()
            val mode = config.autoOpen
            val normalized = TextNormalizer.normalize(typed.trim())
            if (mode == AutoOpen.Off || normalized.length < 2 || query.value != typed) return false
            val state = uiState.value
            if (state.query != typed) return false
            // Query contacts again so an older debounced response cannot open the wrong person.
            val people = if (config.contactsInSearch) contacts.search(typed) else emptyList()
            if (query.value != typed) return false
            val appMatches = state.results.filterIsInstance<SearchResult.AppResult>()
            val otherLabels =
                people.map { it.name } +
                    state.results.mapNotNull {
                        when (it) {
                            is SearchResult.ShortcutResult -> it.shortcut.shortLabel
                            is SearchResult.SettingResult -> it.link.label
                            else -> null
                        }
                    }
            val exact = SearchLearning.exactApp(normalized, appMatches.associate { it.app.key.flatten() to it.app.label }, otherLabels)
            appMatches.firstOrNull { it.app.key.flatten() == exact }?.let { return launch(it.app, null, manual = false) }
            if (mode == AutoOpen.Learned) {
                val eligible =
                    state.results
                        .mapNotNull {
                            when (it) {
                                is SearchResult.AppResult -> it.app.key.flatten()
                                is SearchResult.ShortcutResult -> SlotTarget.shortcutId(it.shortcut.key)
                                else -> null
                            }
                        }.toSet() + people.map { "c:${it.lookupKey}" }
                val scores = SearchLearning.scores(normalized, learning.value.choices)
                val winner = SearchLearning.preferred(scores, eligible)
                val app = appMatches.firstOrNull { it.app.key.flatten() == winner }
                if (app != null) return launch(app.app, null, manual = false)
                // Contact cards require stronger evidence and never place a call automatically.
                val contactWinner = SearchLearning.preferred(scores, eligible, minimum = 3)
                val person = people.firstOrNull { "c:${it.lookupKey}" == contactWinner }
                if (person != null) return contacts.openContact(person)
            }
            if (appMatches.size == 1 && people.isEmpty() && state.results.size == 1) {
                return launch(appMatches.single().app, null, manual = false)
            }
            return false
        }

        suspend fun contactPhoto(uri: String) = contacts.photo(uri)

        /** The app's own shortcuts for its long-press menu. */
        suspend fun shortcutsFor(key: AppKey): List<AppShortcut> = shortcuts.forApp(key)

        fun onAction(action: DrawerAction) {
            when (action) {
                is DrawerAction.AddShortcutToHome -> {
                    io {
                        if (shortcuts.pin(action.shortcut.key)) workspace.addShortcut(action.shortcut)
                    }
                }

                is DrawerAction.Reorder -> {
                    io {
                        settings.update {
                            it.copy(
                                drawerOrder =
                                    action.keys + it.drawerOrder.filterNot(action.keys::contains),
                            )
                        }
                    }
                }

                is DrawerAction.SetLayout -> {
                    io { settings.update { it.copy(drawerLayout = action.layout) } }
                }

                is DrawerAction.SetSuggestions -> {
                    io { settings.update { it.copy(drawerSuggestions = action.show) } }
                }

                is DrawerAction.SetKeyboardOnOpen -> {
                    io { settings.update { it.copy(keyboardOnOpen = action.on) } }
                }

                is DrawerAction.QueryChanged -> {
                    query.value = action.text
                }

                is DrawerAction.Launch -> {
                    launch(action.app, action.origin)
                }

                is DrawerAction.LaunchShortcut -> {
                    launcher.launchShortcut(
                        action.shortcut.key,
                        LaunchSource.Search,
                        action.origin,
                        normalizedQuery = TextNormalizer.normalize(query.value.trim()),
                    )
                }

                DrawerAction.LaunchTopResult -> {
                    launchTop()
                }

                is DrawerAction.AppNotifications -> {
                    launcher.openAppNotifications(action.app.key)
                }

                is DrawerAction.Uninstall -> {
                    launcher.requestUninstall(action.app.key)
                }

                is DrawerAction.AppInfo -> {
                    launcher.openAppInfo(action.app.key, action.origin)
                }

                is DrawerAction.AddToDock -> {
                    io { dock.add(action.app.key) }
                }

                is DrawerAction.RemoveFromDock -> {
                    io { dock.remove(action.app.key) }
                }

                is DrawerAction.AddToHome -> {
                    io { workspace.addApp(action.app.key) }
                }

                is DrawerAction.Rename -> {
                    io { overrides.rename(action.app.key, action.label) }
                }

                is DrawerAction.Hide -> {
                    io { overrides.setHidden(action.app.key, true) }
                }

                is DrawerAction.SetNeverSuggest -> {
                    io { overrides.setNeverSuggest(action.app.key, action.never) }
                }

                is DrawerAction.SetWorkPaused -> {
                    uiState.value.work?.let { apps.setWorkPaused(it.serial, action.paused) }
                }

                is DrawerAction.SetPrivateLocked -> {
                    // The drawer is preserved across the system unlock screen.
                    uiState.value.privateSpace?.let { apps.setWorkPaused(it.serial, action.locked) }
                }

                is DrawerAction.OpenSetting -> {
                    settingsLinks.open(action.link)
                }

                is DrawerAction.LaunchTarget -> {
                    when (val t = action.target) {
                        is SlotTarget.AppTarget -> launcher.launch(t.app.key, LaunchSource.PredictionRow, action.origin)
                        is SlotTarget.ShortcutTarget -> launcher.launchShortcut(t.shortcut.key, LaunchSource.PredictionRow, action.origin)
                        is SlotTarget.ContactTarget -> io { launcher.launchContact(t, LaunchSource.PredictionRow) }
                    }
                }

                is DrawerAction.ContactsPermissionResult -> {
                    contacts.onPermissionChanged()
                    if (!action.granted) io { settings.update { it.copy(contactsInSearch = false) } }
                }

                DrawerAction.DismissContactsPrompt -> {
                    io { settings.update { it.copy(contactsInSearch = false) } }
                }

                is DrawerAction.ContactTap -> {
                    contactTap(action.contact)
                }

                is DrawerAction.ContactCall -> {
                    contactCall(action.contact)
                }

                is DrawerAction.ContactMessage -> {
                    contactMessage(action.contact)
                }

                is DrawerAction.ContactMessenger -> {
                    if (contacts.openMessenger(action.handle)) {
                        contacts.remember(action.contact, ContactAction.Messenger)
                        launcher.logContact(action.contact.lookupKey, ContactAction.Messenger, LaunchSource.Search)
                    }
                }

                is DrawerAction.CallNumber -> {
                    contacts.call(action.number)
                }

                DrawerAction.SearchWeb -> {
                    launcher.searchWeb(query.value.trim())
                }

                DrawerAction.SearchPlayStore -> {
                    launcher.searchPlayStore(query.value.trim())
                }
            }
        }

        private fun search(
            q: String,
            idx: Index,
            l: Learning,
        ): ImmutableList<SearchResult> {
            val trimmed = q.trim()
            val normalized = TextNormalizer.normalize(trimmed)
            if (normalized.isEmpty()) return persistentListOf()
            val out = ArrayList<SearchResult>()
            val digits = trimmed.filter(Char::isDigit)
            val looksLikeNumber = digits.length >= MIN_DIGITS && trimmed.all { it.isDigit() || it in PHONE_CHARS }
            if (looksLikeNumber) out += SearchResult.CallNumber(trimmed)
            out +=
                idx.matcher
                    .search(
                        trimmed,
                        learned = SearchLearning.scores(normalized, l.choices),
                        prior = { prior(l, it) },
                    ).distinct()
            return out.take(MAX_RESULTS).toImmutableList()
        }

        /** Apps break ties by how often they were opened; other kinds rank just below them. */
        private fun prior(
            l: Learning,
            result: SearchResult,
        ): Double =
            when (result) {
                is SearchResult.AppResult -> ln(1.0 + (l.counts[result.app.key.flatten()] ?: 0))
                else -> NON_APP_PRIOR
            }

        private fun launchTop() {
            val state = uiState.value
            when (val top = state.results.firstOrNull()) {
                is SearchResult.AppResult -> {
                    launch(top.app, origin = null)
                }

                is SearchResult.ShortcutResult -> {
                    launcher.launchShortcut(
                        top.shortcut.key,
                        LaunchSource.Search,
                        normalizedQuery = TextNormalizer.normalize(query.value.trim()),
                    )
                }

                is SearchResult.SettingResult -> {
                    settingsLinks.open(top.link)
                }

                is SearchResult.CallNumber -> {
                    contacts.call(top.number)
                }

                null -> {
                    val contact = state.contacts.firstOrNull()
                    when {
                        contact != null -> contactTap(contact)
                        state.query.isNotBlank() -> launcher.searchWeb(state.query.trim())
                    }
                }
            }
        }

        private fun contactTap(contact: Contact) {
            val typed = TextNormalizer.normalize(query.value.trim())
            io { log.recordContactChoice(typed, contact.lookupKey) }
            when (uiState.value.lastContactActions[contact.lookupKey]) {
                ContactAction.Message -> {
                    contactMessage(contact)
                }

                ContactAction.Messenger -> {
                    contact.messengers.firstOrNull()?.let { onAction(DrawerAction.ContactMessenger(contact, it)) }
                        ?: contactCall(contact)
                }

                else -> {
                    contactCall(contact)
                }
            }
        }

        private fun contactCall(contact: Contact) {
            val number = contact.phones.firstOrNull() ?: return run { contacts.openContact(contact) }
            if (contacts.call(number)) {
                contacts.remember(contact, ContactAction.Call)
                launcher.logContact(contact.lookupKey, ContactAction.Call, LaunchSource.Search)
            }
        }

        private fun contactMessage(contact: Contact) {
            val number = contact.phones.firstOrNull() ?: return
            if (contacts.message(number)) {
                contacts.remember(contact, ContactAction.Message)
                launcher.logContact(contact.lookupKey, ContactAction.Message, LaunchSource.Search)
            }
        }

        private fun launch(
            app: App,
            origin: LaunchOrigin?,
            manual: Boolean = true,
        ): Boolean {
            val normalized = TextNormalizer.normalize(query.value.trim())
            val source = if (normalized.isEmpty()) LaunchSource.Drawer else LaunchSource.Search
            return launcher.launch(app.key, source, origin, normalizedQuery = normalized.takeIf { manual && it.isNotEmpty() })
        }

        private fun io(block: suspend () -> Unit) {
            viewModelScope.launch { block() }
        }

        private companion object {
            const val MAX_RESULTS = 40
            const val MIN_DIGITS = 3
            const val PHONE_CHARS = "+-() "
            const val NON_APP_PRIOR = -0.5
            const val MAX_ACTIONS = 4
            const val CONTACT_DEBOUNCE_MS = 60L

            /**
             * Computed only while home is started (plus a short grace for rotation-like blips): a
             * launcher lives for weeks, and every chat message or launch would otherwise rebuild
             * the search index while another app is in front.
             */
            val WHILE_SHOWN = SharingStarted.WhileSubscribed(5_000L)
        }
    }

private fun sectionsOf(list: List<App>): ImmutableList<DrawerSection> =
    list
        .groupBy { ScriptIndex.of(it.label) }
        .map { (index, members) -> DrawerSection(index, members.toImmutableList()) }
        .toImmutableList()
