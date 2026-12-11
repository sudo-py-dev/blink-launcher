package com.blink.launcher.feature.launcher.home

import android.app.Activity
import android.appwidget.AppWidgetHostView
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.blink.launcher.core.data.apps.AppOverridesRepository
import com.blink.launcher.core.data.apps.AppsRepository
import com.blink.launcher.core.data.apps.IconCache
import com.blink.launcher.core.data.dock.DockRepository
import com.blink.launcher.core.data.dots.NotificationDotsRepository
import com.blink.launcher.core.data.launch.LaunchOrigin
import com.blink.launcher.core.data.launch.LaunchUseCase
import com.blink.launcher.core.data.settings.BlinkSettings
import com.blink.launcher.core.data.settings.SettingsRepository
import com.blink.launcher.core.data.shortcuts.ShortcutsRepository
import com.blink.launcher.core.data.slots.ArcSlots
import com.blink.launcher.core.data.slots.ArcSlotsRepository
import com.blink.launcher.core.data.state.AppStateRepository
import com.blink.launcher.core.data.system.HomeRoleRepository
import com.blink.launcher.core.data.system.SystemShade
import com.blink.launcher.core.data.usage.UsageImporter
import com.blink.launcher.core.data.widgets.WidgetHostRepository
import com.blink.launcher.core.data.workspace.WorkspaceRepository
import com.blink.launcher.core.model.App
import com.blink.launcher.core.model.AppKey
import com.blink.launcher.core.model.AppShortcut
import com.blink.launcher.core.model.HomeItem
import com.blink.launcher.core.model.LaunchSource
import com.blink.launcher.core.model.SlotTarget
import com.blink.launcher.core.model.ThemeMode
import com.blink.launcher.core.model.WidgetProvider
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
data class HomeUiState(
    val isDefaultHome: Boolean = true,
    val canRequestDefaultHome: Boolean = false,
    val dock: ImmutableList<App> = persistentListOf(),
    /** Blink arc slots, easiest-to-reach first. Changes only between home visits. */
    val slots: ImmutableList<SlotTarget> = persistentListOf(),
    val pinnedSlots: ImmutableSet<Int> = persistentSetOf(),
    val items: ImmutableList<HomeItem> = persistentListOf(),
    val settings: BlinkSettings = BlinkSettings(),
    /** "package#serial" keys with a notification dot (empty when dots are off). */
    val dots: ImmutableSet<String> = persistentSetOf(),
    /** First 3 days, until the arc is used once: a gentle "press and hold" hint. */
    val showArcHint: Boolean = false,
    /** Once, 7 days in, if usage access was never granted. */
    val showUsageReask: Boolean = false,
) {
    val pageCount: Int get() = (items.maxOfOrNull { it.cell.page } ?: 0) + 1
}

sealed interface HomeAction {
    /** Home became visible (ON_RESUME): restart the time-to-launch clock, re-check the home role. */
    data object Resumed : HomeAction

    /** Home left the screen (ON_PAUSE). */
    data object Paused : HomeAction

    data object SetAsDefaultHomeClicked : HomeAction

    data class Launch(
        val app: App,
        val origin: LaunchOrigin?,
        val source: LaunchSource = LaunchSource.Dock,
    ) : HomeAction

    data class LaunchShortcut(
        val shortcut: AppShortcut,
        val origin: LaunchOrigin?,
    ) : HomeAction

    data class AppInfo(
        val app: App,
        val origin: LaunchOrigin?,
    ) : HomeAction

    data class AddFromDrawer(
        val app: App,
        val page: Int,
        val x: Int,
        val y: Int,
        val fromDock: Boolean = false,
    ) : HomeAction

    data class AddToDock(
        val app: App,
        val index: Int = Int.MAX_VALUE,
        val homeId: Long? = null,
    ) : HomeAction

    data class RemoveFromDock(
        val app: App,
    ) : HomeAction

    data class Move(
        val id: Long,
        val page: Int,
        val x: Int,
        val y: Int,
    ) : HomeAction

    data class DropOnto(
        val draggedId: Long,
        val targetId: Long,
        val folderTitle: String,
    ) : HomeAction

    data class Remove(
        val id: Long,
    ) : HomeAction

    data class RenameFolder(
        val id: Long,
        val title: String,
    ) : HomeAction

    data class RemoveFromFolder(
        val entryId: Long,
    ) : HomeAction

    data class Resize(
        val id: Long,
        val spanX: Int,
        val spanY: Int,
    ) : HomeAction

    data class AddWidget(
        val provider: WidgetProvider,
        val page: Int,
    ) : HomeAction

    data class TogglePin(
        val slot: Int,
        val target: SlotTarget,
    ) : HomeAction

    data class LaunchTarget(
        val target: SlotTarget,
        val origin: LaunchOrigin?,
        val source: LaunchSource,
    ) : HomeAction

    /** The usage-access re-ask was answered; the route opens settings itself when the user agreed. */
    data object UsageReaskAnswered : HomeAction

    /** Edit bar's theme button: System, then Light, Dark, Black, and around again. */
    data object CycleTheme : HomeAction
}

/** Steps of adding a widget that need an Activity. */
sealed interface WidgetRequest {
    data class Bind(
        val intent: Intent,
    ) : WidgetRequest

    data object Configure : WidgetRequest
}

private data class PendingWidget(
    val appWidgetId: Int,
    val provider: WidgetProvider,
    val page: Int,
)

private data class RoleState(
    val isDefault: Boolean = true,
    val canRequest: Boolean = false,
)

@HiltViewModel
class HomeViewModel
    @Inject
    constructor(
        private val homeRole: HomeRoleRepository,
        private val dock: DockRepository,
        private val launcher: LaunchUseCase,
        private val shade: SystemShade,
        private val arcSlots: ArcSlotsRepository,
        private val workspace: WorkspaceRepository,
        private val shortcuts: ShortcutsRepository,
        private val widgets: WidgetHostRepository,
        private val overrides: AppOverridesRepository,
        private val appState: AppStateRepository,
        private val usage: UsageImporter,
        private val apps: AppsRepository,
        private val settings: SettingsRepository,
        dots: NotificationDotsRepository,
        val icons: IconCache,
    ) : ViewModel() {
        private val role = MutableStateFlow(RoleState())

        private val base =
            combine(role, dock.dock, arcSlots.slots, workspace.items) { r, d, s: ArcSlots, items ->
                HomeUiState(r.isDefault, r.canRequest, d, s.items, s.pinned, items)
            }

        private val usageGranted = MutableStateFlow(usage.hasAccess())

        val uiState: StateFlow<HomeUiState> =
            combine(base, settings.settings, dots.dots, appState.state, usageGranted) { state, s, d, app, granted ->
                val now = System.currentTimeMillis()
                val age = if (app.firstRunAt == 0L) 0L else now - app.firstRunAt
                state.copy(
                    settings = s,
                    dots = if (s.notificationDots) d.toImmutableSet() else persistentSetOf(),
                    showArcHint = !app.arcUsed && age < HINT_DAYS_MS,
                    showUsageReask = !granted && !app.usageReasked && age >= REASK_DAYS_MS,
                )
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), HomeUiState())

        init {
            viewModelScope.launch { appState.ensureFirstRun(System.currentTimeMillis()) }
            // No widget is being added yet: any id the host holds beyond home's was leaked.
            viewModelScope.launch { widgets.releaseOrphans(workspace.widgetIds()) }
        }

        fun usageAccessIntent(): Intent = usage.accessIntent()

        private val _launchRequests = Channel<Intent>(Channel.BUFFERED)

        /** One-shot intents the screen must start for a result (the system role dialog). */
        val launchRequests: Flow<Intent> = _launchRequests.receiveAsFlow()

        private val _widgetRequests = Channel<WidgetRequest>(Channel.BUFFERED)
        val widgetRequests: Flow<WidgetRequest> = _widgetRequests.receiveAsFlow()
        private var pendingWidget: PendingWidget? = null
        private var allocatingWidget = false

        fun onAction(action: HomeAction) {
            when (action) {
                HomeAction.Paused -> {
                    arcSlots.setHomeShown(false)
                }

                HomeAction.Resumed -> {
                    launcher.onHomeVisible()
                    arcSlots.setHomeShown(true)
                    // Back from the private space unlock prompt: its apps may only be readable now.
                    if (apps.profiles.value.any { it.isPrivate || it.isWork }) apps.refresh()
                    usageGranted.value = usage.hasAccess()
                    arcSlots.recompute()
                    role.value = RoleState(homeRole.isDefaultHome(), homeRole.requestDefaultHomeIntent() != null)
                }

                HomeAction.SetAsDefaultHomeClicked -> {
                    homeRole.requestDefaultHomeIntent()?.let(_launchRequests::trySend)
                }

                is HomeAction.Launch -> {
                    launcher.launch(action.app.key, action.source, action.origin)
                }

                is HomeAction.LaunchShortcut -> {
                    launcher.launchShortcut(action.shortcut.key, LaunchSource.Shortcut, action.origin)
                }

                is HomeAction.LaunchTarget -> {
                    when (val t = action.target) {
                        is SlotTarget.AppTarget -> {
                            launcher.launch(t.app.key, action.source, action.origin)
                        }

                        is SlotTarget.ShortcutTarget -> {
                            launcher.launchShortcut(
                                t.shortcut.key,
                                action.source,
                                action.origin,
                            )
                        }

                        is SlotTarget.ContactTarget -> {
                            io { launcher.launchContact(t, action.source) }
                        }
                    }
                }

                is HomeAction.CycleTheme -> {
                    io {
                        settings.update {
                            val modes = ThemeMode.entries
                            it.copy(themeMode = modes[(it.themeMode.ordinal + 1) % modes.size])
                        }
                    }
                }

                is HomeAction.UsageReaskAnswered -> {
                    io { appState.update { it.copy(usageReasked = true) } }
                }

                is HomeAction.AppInfo -> {
                    launcher.openAppInfo(action.app.key, action.origin)
                }

                is HomeAction.AddFromDrawer -> {
                    io {
                        if (workspace.addAppAt(action.app.key, action.page, action.x, action.y, relocateExisting = true) &&
                            action.fromDock
                        ) {
                            dock.remove(action.app.key)
                        }
                    }
                }

                is HomeAction.AddToDock -> {
                    io {
                        if (dock.place(action.app.key, action.index)) action.homeId?.let { workspace.remove(it) }
                    }
                }

                is HomeAction.RemoveFromDock -> {
                    io { dock.remove(action.app.key) }
                }

                is HomeAction.Move -> {
                    io { workspace.move(action.id, action.page, action.x, action.y) }
                }

                is HomeAction.DropOnto -> {
                    io { workspace.dropOnto(action.draggedId, action.targetId, action.folderTitle) }
                }

                is HomeAction.Remove -> {
                    io { workspace.remove(action.id)?.let(widgets::delete) }
                }

                is HomeAction.RenameFolder -> {
                    io { workspace.renameFolder(action.id, action.title) }
                }

                is HomeAction.RemoveFromFolder -> {
                    io { workspace.removeFromFolder(action.entryId) }
                }

                is HomeAction.Resize -> {
                    io { workspace.resize(action.id, action.spanX, action.spanY) }
                }

                is HomeAction.AddWidget -> {
                    startAddWidget(action.provider, action.page)
                }

                is HomeAction.TogglePin -> {
                    io {
                        overrides.togglePin(
                            action.slot,
                            action.target.id,
                            currentlyPinned =
                                action.slot in uiState.value.pinnedSlots,
                        )
                        arcSlots.recompute()
                    }
                }
            }
        }

        /** Swipe down on home. False when the platform refused, so the caller opens search instead. */
        fun expandNotifications(): Boolean = shade.expandNotifications()

        suspend fun shortcutsFor(key: AppKey): List<AppShortcut> = shortcuts.forApp(key)

        fun createWidgetView(
            context: Context,
            appWidgetId: Int,
        ): AppWidgetHostView? = widgets.createView(context, appWidgetId)

        fun reportWidgetSize(
            view: AppWidgetHostView,
            widthDp: Float,
            heightDp: Float,
        ) = widgets.reportSize(view, widthDp, heightDp)

        suspend fun widgetProviders(): List<WidgetProvider> = widgets.providers()

        suspend fun widgetPreview(
            provider: WidgetProvider,
            sizePx: Int,
        ) = widgets.preview(provider, sizePx)

        fun startWidgetHost() = widgets.startListening()

        fun stopWidgetHost() = widgets.stopListening()

        fun onBindResult(granted: Boolean) {
            val pending = pendingWidget ?: return
            if (granted) afterBind(pending) else cancelPending()
        }

        /** Runs the configure activity for the pending widget, then places it. */
        fun configurePending(activity: Activity) {
            val pending = pendingWidget ?: return
            viewModelScope.launch {
                if (widgets.configure(activity, pending.appWidgetId)) place(pending) else cancelPending()
            }
        }

        private fun startAddWidget(
            provider: WidgetProvider,
            page: Int,
        ) {
            if (pendingWidget != null || allocatingWidget) return
            allocatingWidget = true
            viewModelScope.launch {
                try {
                    val id = widgets.allocate() ?: return@launch
                    val pending = PendingWidget(id, provider, page)
                    pendingWidget = pending
                    if (widgets.bindIfAllowed(id, provider)) {
                        afterBind(pending)
                    } else {
                        val intent = widgets.bindIntent(id, provider) ?: return@launch cancelPending()
                        _widgetRequests.trySend(WidgetRequest.Bind(intent))
                    }
                } finally {
                    allocatingWidget = false
                }
            }
        }

        private fun afterBind(pending: PendingWidget) {
            viewModelScope.launch {
                if (widgets.needsConfigure(pending.appWidgetId)) {
                    _widgetRequests.trySend(WidgetRequest.Configure)
                } else {
                    place(pending)
                }
            }
        }

        private suspend fun place(pending: PendingWidget) {
            val placed =
                workspace.addWidget(
                    pending.appWidgetId,
                    pending.provider.provider,
                    pending.provider.userSerial,
                    pending.provider.spanX,
                    pending.provider.spanY,
                    pending.page,
                )
            if (placed == null) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { widgets.delete(pending.appWidgetId) }
            }
            pendingWidget = null
        }

        /** The pending widget cannot go on (no activity to configure it in): release it. */
        fun cancelPendingWidget() = cancelPending()

        private fun cancelPending() {
            val pending = pendingWidget ?: return
            pendingWidget = null
            viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { widgets.delete(pending.appWidgetId) }
        }

        private companion object {
            /** Home state is only recomputed while home is started (dots, launches change it often). */
            const val STOP_MS = 5_000L
            val HINT_DAYS_MS =
                java.util.concurrent.TimeUnit.DAYS
                    .toMillis(3)
            val REASK_DAYS_MS =
                java.util.concurrent.TimeUnit.DAYS
                    .toMillis(7)
        }

        private fun io(block: suspend () -> Unit) {
            viewModelScope.launch { block() }
        }
    }
