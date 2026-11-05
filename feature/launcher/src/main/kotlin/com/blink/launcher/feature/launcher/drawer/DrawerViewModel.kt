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
import com.blink.launcher.core.data.shortcuts.ShortcutsRepository
import com.blink.launcher.core.data.workspace.WorkspaceRepository
import com.blink.launcher.core.model.App
import com.blink.launcher.core.model.AppKey
import com.blink.launcher.core.model.AppShortcut
import com.blink.launcher.core.model.Contact
import com.blink.launcher.core.model.ContactAction
import com.blink.launcher.core.model.LaunchSource
import com.blink.launcher.core.model.Messenger
import com.blink.launcher.core.model.MessengerHandle
import com.blink.launcher.core.model.ProfileState
import com.blink.launcher.core.model.ScriptIndex
import com.blink.launcher.core.prediction.search.SearchItem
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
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

    data class ContactResult(
        val contact: Contact,
    ) : SearchResult

    data class CallNumber(
        val number: String,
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
    val dockKeys: ImmutableSet<AppKey> = persistentSetOf(),
    val dockFull: Boolean = false,
    val neverSuggest: ImmutableSet<String> = persistentSetOf(),
    val lastContactActions: ImmutableMap<String, ContactAction> = persistentMapOf(),
    /** Installed messenger apps, for the contact row's messenger button icon. */
    val messengerApps: ImmutableMap<Messenger, AppKey> = persistentMapOf(),
)

sealed interface DrawerAction {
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

    /** Tap on a contact row: repeats the last action used for that person (Call by default). */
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
    val contacts: List<Contact>,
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
        log: LaunchLogRepository,
        private val shortcuts: ShortcutsRepository,
        private val contacts: ContactsRepository,
        private val dock: DockRepository,
        private val workspace: WorkspaceRepository,
        private val overrides: AppOverridesRepository,
        private val launcher: LaunchUseCase,
    ) : ViewModel() {
        private val query = MutableStateFlow("")

        private val index =
            combine(apps.apps, shortcuts.all, contacts.contacts) { appList, shortcutList, contactList ->
                val labels = appList.associate { it.key to it.label }
                val items = ArrayList<SearchItem<SearchResult>>()
                appList.forEach { items += SearchItem(SearchResult.AppResult(it), it.key.flatten(), it.label) }
                shortcutList.forEach { s ->
                    val appLabel = s.appKey?.let(labels::get).orEmpty()
                    items += SearchItem(SearchResult.ShortcutResult(s, appLabel), "s:${s.key.flatten()}", s.shortLabel)
                }
                contactList.forEach { c ->
                    val result = SearchResult.ContactResult(c)
                    items += SearchItem(result, "c:${c.lookupKey}", c.name)
                    c.nickname?.let { items += SearchItem(result, "c:${c.lookupKey}", it) }
                }
                Index(SearchMatcher(items), contactList)
            }.flowOn(Dispatchers.Default)
                .stateIn(viewModelScope, SharingStarted.Eagerly, Index(SearchMatcher(emptyList()), emptyList()))

        private val sections =
            apps.apps
                .map { list -> sectionsOf(list.filter { !it.isWorkProfile }) to sectionsOf(list.filter { it.isWorkProfile }) }
                .flowOn(Dispatchers.Default)
                .stateIn(viewModelScope, SharingStarted.Eagerly, persistentListOf<DrawerSection>() to persistentListOf())

        private val learning =
            combine(log.recentLaunchCounts(), log.learnedChoices(), ::Learning)
                .stateIn(viewModelScope, SharingStarted.Eagerly, Learning())

        private val extras =
            combine(
                dock.dock,
                overrides.overrides.map { o -> o.values.filter { it.neverSuggest }.map { it.appKey }.toSet() },
                apps.profiles,
                contacts.lastActions,
                ::Extras,
            ).stateIn(viewModelScope, SharingStarted.Eagerly, Extras())

        val uiState: StateFlow<DrawerUiState> =
            combine(query, index, sections, learning, extras) { q, idx, (personal, work), l, x ->
                val workProfile = x.profiles.firstOrNull { it.isWork }
                val visible = apps.apps.value
                DrawerUiState(
                    query = q,
                    results = search(q, idx, l),
                    sections = personal,
                    workSections = work,
                    work = workProfile?.let { WorkProfileUi(it.userSerial, it.paused) },
                    dockKeys = x.dock.map { it.key }.toImmutableSet(),
                    dockFull = x.dock.size >= DockRepository.MAX_SLOTS,
                    neverSuggest = x.neverSuggest.toImmutableSet(),
                    lastContactActions = x.lastActions.toImmutableMap(),
                    messengerApps =
                        Messenger.entries
                            .mapNotNull { m -> visible.firstOrNull { it.key.packageName == m.packageName && !it.isWorkProfile }?.let { m to it.key } }
                            .toMap()
                            .toImmutableMap(),
                )
            }.flowOn(Dispatchers.Default)
                .stateIn(viewModelScope, SharingStarted.Eagerly, DrawerUiState())

        fun onAction(action: DrawerAction) {
            when (action) {
                is DrawerAction.QueryChanged -> query.value = action.text
                is DrawerAction.Launch -> launch(action.app, action.origin)
                is DrawerAction.LaunchShortcut -> shortcuts.start(action.shortcut.key, action.origin)
                DrawerAction.LaunchTopResult -> launchTop()
                is DrawerAction.AppInfo -> launcher.openAppInfo(action.app.key, action.origin)
                is DrawerAction.AddToDock -> io { dock.add(action.app.key) }
                is DrawerAction.RemoveFromDock -> io { dock.remove(action.app.key) }
                is DrawerAction.AddToHome -> io { workspace.addApp(action.app.key) }
                is DrawerAction.Rename -> io { overrides.rename(action.app.key, action.label) }
                is DrawerAction.Hide -> io { overrides.setHidden(action.app.key, true) }
                is DrawerAction.SetNeverSuggest -> io { overrides.setNeverSuggest(action.app.key, action.never) }
                is DrawerAction.SetWorkPaused -> uiState.value.work?.let { apps.setWorkPaused(it.serial, action.paused) }
                is DrawerAction.ContactTap -> contactTap(action.contact)
                is DrawerAction.ContactCall -> contactCall(action.contact)
                is DrawerAction.ContactMessage -> contactMessage(action.contact)
                is DrawerAction.ContactMessenger -> {
                    if (contacts.openMessenger(action.handle)) contacts.remember(action.contact, ContactAction.Messenger)
                }
                is DrawerAction.CallNumber -> contacts.call(action.number)
                DrawerAction.SearchWeb -> launcher.searchWeb(query.value.trim())
                DrawerAction.SearchPlayStore -> launcher.searchPlayStore(query.value.trim())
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
                idx.matcher.search(trimmed, learned = l.choices[normalized].orEmpty(), prior = { prior(l, it) }).distinct()
            if (looksLikeNumber) {
                idx.contacts
                    .filter { c -> c.phones.any { it.filter(Char::isDigit).contains(digits) } }
                    .map { SearchResult.ContactResult(it) }
                    .filter { it !in out }
                    .forEach { out += it }
            }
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
                is SearchResult.AppResult -> launch(top.app, origin = null)
                is SearchResult.ShortcutResult -> shortcuts.start(top.shortcut.key, null)
                is SearchResult.ContactResult -> contactTap(top.contact)
                is SearchResult.CallNumber -> contacts.call(top.number)
                null -> if (state.query.isNotBlank()) launcher.searchWeb(state.query.trim())
            }
        }

        private fun contactTap(contact: Contact) {
            when (uiState.value.lastContactActions[contact.lookupKey]) {
                ContactAction.Message -> contactMessage(contact)
                ContactAction.Messenger ->
                    contact.messengers.firstOrNull()?.let { onAction(DrawerAction.ContactMessenger(contact, it)) } ?: contactCall(contact)
                else -> contactCall(contact)
            }
        }

        private fun contactCall(contact: Contact) {
            val number = contact.phones.firstOrNull() ?: return run { contacts.openContact(contact) }
            if (contacts.call(number)) contacts.remember(contact, ContactAction.Call)
        }

        private fun contactMessage(contact: Contact) {
            val number = contact.phones.firstOrNull() ?: return
            if (contacts.message(number)) contacts.remember(contact, ContactAction.Message)
        }

        private fun launch(
            app: App,
            origin: LaunchOrigin?,
        ) {
            val normalized = TextNormalizer.normalize(query.value.trim())
            val source = if (normalized.isEmpty()) LaunchSource.Drawer else LaunchSource.Search
            launcher.launch(app.key, source, origin, normalizedQuery = normalized.ifEmpty { null })
        }

        private fun io(block: suspend () -> Unit) {
            viewModelScope.launch { block() }
        }

        private companion object {
            const val MAX_RESULTS = 40
            const val MIN_DIGITS = 3
            const val PHONE_CHARS = "+-() "
            const val NON_APP_PRIOR = -0.5
        }
    }

private fun sectionsOf(list: List<App>): ImmutableList<DrawerSection> =
    list
        .groupBy { ScriptIndex.of(it.label) }
        .map { (index, members) -> DrawerSection(index, members.toImmutableList()) }
        .toImmutableList()
