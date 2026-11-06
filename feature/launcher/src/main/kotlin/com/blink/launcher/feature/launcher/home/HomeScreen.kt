package com.blink.launcher.feature.launcher.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.blink.launcher.core.model.App
import com.blink.launcher.core.model.AppShortcut
import com.blink.launcher.core.model.HomeItem
import com.blink.launcher.core.ui.BlinkTheme
import com.blink.launcher.feature.launcher.R
import com.blink.launcher.feature.launcher.common.AppIcon
import com.blink.launcher.feature.launcher.common.AppShortcutItems
import com.blink.launcher.feature.launcher.common.PageIndicator
import com.blink.launcher.feature.launcher.common.rememberBlinkHaptics
import com.blink.launcher.feature.launcher.common.rememberLaunchOriginTracker
import com.blink.launcher.feature.launcher.common.trackLaunchOrigin
import com.blink.launcher.feature.launcher.drawer.DrawerAppDrag
import com.blink.launcher.feature.launcher.drawer.LocalDrawerAppDrag
import com.blink.launcher.feature.launcher.drawer.drawerAppGestures
import com.blink.launcher.feature.launcher.voice.VoiceMicButton
import com.blink.launcher.feature.launcher.voice.VoiceMicController
import com.blink.launcher.feature.launcher.voice.VoiceMicPopup
import kotlinx.collections.immutable.ImmutableList

/**
 * Calm home: wallpaper, optional pages, the dock. Pinch in for edit mode (widgets, wallpaper,
 * pages, settings). The set-as-default card shows only while it is needed.
 */
@Composable
fun HomeScreen(
    state: HomeUiState,
    callbacks: ItemCallbacks,
    pager: PagerState,
    editMode: Boolean,
    onEditModeChange: (Boolean) -> Unit,
    drag: DragState,
    hits: HitRegistry,
    onOpenWidgets: () -> Unit,
    onOpenSettings: () -> Unit,
    showPredictionRow: Boolean,
    onUsageReask: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onVoice: (() -> Unit)? = null,
    voiceMic: VoiceMicController? = null,
    onSearch: (() -> Unit)? = null,
) {
    val tokens = BlinkTheme.tokens
    var openFolder by remember { mutableStateOf<Long?>(null) }
    val density = LocalDensity.current
    val statusTop = WindowInsets.statusBars.getTop(density)
    val removeZoneBottom = statusTop + with(density) { REMOVE_ZONE.toPx() }
    val onAction = callbacks.onAction
    val withFolders =
        remember(callbacks) {
            ItemCallbacks(callbacks.onAction, callbacks.shortcutsFor) {
                openFolder =
                    it.id
            }
        }

    BackHandler(enabled = editMode) { onEditModeChange(false) }

    Box(
        modifier
            .fillMaxSize()
            .pinchIn(enabled = !editMode) { onEditModeChange(true) }
            .tapEmptyToExit(enabled = editMode, hits = hits) { onEditModeChange(false) },
    ) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = tokens.spaceL),
            verticalArrangement = Arrangement.Bottom,
        ) {
            Spacer(Modifier.height(tokens.spaceXl))
            Workspace(
                state = state,
                pager = pager,
                editMode = editMode,
                drag = drag,
                hits = hits,
                callbacks = withFolders,
                removeZoneBottom = { removeZoneBottom },
                modifier = Modifier.weight(1f),
            )
            PageIndicator(
                pages = pager.pageCount,
                current = pager.currentPage,
                activeColor = Color.White.copy(alpha = 0.95f),
                inactiveColor = Color.White.copy(alpha = 0.5f),
            )
            if (!state.isDefaultHome && state.canRequestDefaultHome && !editMode) {
                DefaultHomeCard(onSetDefault = { onAction(HomeAction.SetAsDefaultHomeClicked) })
                Spacer(Modifier.height(tokens.spaceS))
            }
            if (!editMode) {
                if (state.showUsageReask) UsageReaskCard(onUsageReask)
                if (showPredictionRow) PredictionRow(state.slots, onAction)
                if (state.showArcHint) ArcHint()
                if (onSearch != null || voiceMic != null) {
                    Box(Modifier.align(Alignment.CenterHorizontally)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(tokens.spaceM)) {
                            if (onSearch != null) HomeSearchButton(onSearch)
                            if (voiceMic != null) VoiceMicButton(voiceMic)
                        }
                        if (voiceMic != null) VoiceMicPopup(voiceMic)
                    }
                }
            }
            // The dock and the edit bar trade places with a short fade and lift.
            AnimatedContent(
                targetState = editMode,
                transitionSpec = {
                    (fadeIn(tween(EDIT_SWAP_MS)) + slideInVertically(tween(EDIT_SWAP_MS)) { it / 4 }) togetherWith
                        (fadeOut(tween(EDIT_SWAP_MS / 2)) + slideOutVertically(tween(EDIT_SWAP_MS / 2)) { it / 4 })
                },
                label = "dock-or-edit-bar",
            ) { editing ->
                if (editing) {
                    EditToolbar(
                        onWidgets = onOpenWidgets,
                        onVoice =
                            onVoice?.let { voice ->
                                {
                                    onEditModeChange(false)
                                    voice()
                                }
                            },
                        onSettings = onOpenSettings,
                        onDone = { onEditModeChange(false) },
                    )
                } else {
                    Dock(
                        drag = drag,
                        apps = state.dock,
                        dots = state.dots,
                        hits = hits,
                        shortcutsFor = callbacks.shortcutsFor,
                        onAction = onAction,
                    )
                }
            }
        }
        if (!drag.fromDrawer) {
            RemoveZone(drag, removeZoneBottom, Modifier.align(Alignment.TopCenter).statusBarsPadding())
            DragShadow(drag, state)
        }
        val folder = state.items.firstOrNull { it.id == openFolder } as? HomeItem.Folder
        if (folder != null) {
            FolderOverlay(folder, state.dots, callbacks.shortcutsFor, onAction) { openFolder = null }
        } else if (openFolder != null) {
            openFolder = null
        }
    }
}

@Composable
internal fun HomeSearchButton(
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FilledTonalIconButton(onClick = onSearch, modifier = modifier.size(48.dp)) {
        Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.home_search))
    }
}

@Composable
private fun Dock(
    drag: DragState,
    apps: ImmutableList<App>,
    dots: Set<String>,
    hits: HitRegistry,
    shortcutsFor: suspend (App) -> List<AppShortcut>,
    onAction: (HomeAction) -> Unit,
) {
    val bridge = LocalDrawerAppDrag.current
    CompositionLocalProvider(LocalDrawerAppDrag provides DrawerAppDrag(drag, fromDock = true, onDrop = { bridge?.onDrop?.invoke() })) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned {
                        drag.dockBounds = it.boundsInRoot()
                    }.padding(vertical = BlinkTheme.tokens.spaceM),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            apps.forEach { app ->
                key(app.key) { DockIcon(app, "${app.key.packageName}#${app.key.userSerial}" in dots, hits, shortcutsFor, onAction) }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DockIcon(
    app: App,
    dot: Boolean,
    hits: HitRegistry,
    shortcutsFor: suspend (App) -> List<AppShortcut>,
    onAction: (HomeAction) -> Unit,
) {
    val tracker = rememberLaunchOriginTracker()
    val haptics = rememberBlinkHaptics()
    var menuOpen by remember { mutableStateOf(false) }
    val hitKey = "dock-${app.key.flatten()}"
    DisposableEffect(hitKey) { onDispose { hits.remove(hitKey) } }
    Box(Modifier.onGloballyPositioned { hits.put(hitKey, it.boundsInRoot()) }) {
        AppIcon(
            key = app.key,
            size = BlinkTheme.tokens.iconM,
            modifier =
                Modifier
                    .trackLaunchOrigin(tracker)
                    .semantics { contentDescription = app.label }
                    .drawerAppGestures(
                        app = app,
                        onTap = { onAction(HomeAction.Launch(app, tracker.origin())) },
                        onMenu = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            menuOpen = true
                        },
                    ),
        )
        if (dot) NotificationDot(Modifier.align(Alignment.TopEnd))
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            AppShortcutItems(app.key, { shortcutsFor(app) }) { s ->
                menuOpen = false
                onAction(HomeAction.LaunchShortcut(s, tracker.origin()))
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.menu_remove_from_dock)) },
                leadingIcon = { Icon(Icons.Rounded.RemoveCircleOutline, contentDescription = null) },
                onClick = {
                    menuOpen = false
                    onAction(HomeAction.RemoveFromDock(app))
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.menu_app_info)) },
                leadingIcon = { Icon(Icons.Rounded.Info, contentDescription = null) },
                onClick = {
                    menuOpen = false
                    onAction(HomeAction.AppInfo(app, tracker.origin()))
                },
            )
        }
    }
}

@Composable
private fun DefaultHomeCard(onSetDefault: () -> Unit) {
    val tokens = BlinkTheme.tokens
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(tokens.spaceL),
            verticalArrangement = Arrangement.spacedBy(tokens.spaceS),
        ) {
            Text(stringResource(R.string.home_default_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.home_default_body), style = MaterialTheme.typography.bodyMedium)
            Button(onClick = onSetDefault, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.home_default_action))
            }
        }
    }
}

private val REMOVE_ZONE = 96.dp
private const val EDIT_SWAP_MS = 240
