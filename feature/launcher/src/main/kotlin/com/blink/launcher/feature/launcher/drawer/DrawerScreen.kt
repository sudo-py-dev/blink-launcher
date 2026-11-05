package com.blink.launcher.feature.launcher.drawer

import android.text.BidiFormatter
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blink.launcher.core.model.App
import com.blink.launcher.core.model.Contact
import com.blink.launcher.core.ui.BlinkTheme
import com.blink.launcher.feature.launcher.R
import com.blink.launcher.feature.launcher.common.AppIcon
import com.blink.launcher.feature.launcher.common.ShortcutIcon
import com.blink.launcher.feature.launcher.common.rememberLaunchOriginTracker
import com.blink.launcher.feature.launcher.common.trackLaunchOrigin
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.launch

/**
 * The drawer/search sheet: results above, the search box at the bottom for one-hand reach.
 * [handleModifier] makes the search bar a drag handle for closing the sheet.
 */
@Suppress("ModifierParameter") // Two modifiers on purpose: the sheet's, and the search bar's drag handle.
@Composable
fun DrawerScreen(
    state: DrawerUiState,
    query: String,
    onQueryChange: (String) -> Unit,
    focusRequester: FocusRequester,
    onAction: (DrawerAction) -> Unit,
    handleModifier: Modifier,
    modifier: Modifier = Modifier,
) {
    var renaming by remember { mutableStateOf<App?>(null) }
    val menu = AppMenuHandler(state, onAction) { renaming = it }
    Surface(modifier = modifier, color = MaterialTheme.colorScheme.surface.copy(alpha = SHEET_ALPHA)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Box(Modifier.weight(1f)) {
                when {
                    query.isBlank() -> AllApps(state, menu, onAction)
                    state.results.isEmpty() -> NoResults(query, onAction)
                    else -> Results(state, menu, onAction)
                }
            }
            SearchBar(
                query = query,
                onQueryChange = onQueryChange,
                focusRequester = focusRequester,
                onSubmit = { onAction(DrawerAction.LaunchTopResult) },
                modifier = handleModifier.navigationBarsPadding().imePadding(),
            )
        }
    }
    renaming?.let { app -> RenameDialog(app, onDismiss = { renaming = null }) { onAction(DrawerAction.Rename(app, it)) } }
}

/** Shared long-press menu wiring for app rows. */
private class AppMenuHandler(
    val state: DrawerUiState,
    val onAction: (DrawerAction) -> Unit,
    val onRename: (App) -> Unit,
)

@Composable
private fun SearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    focusRequester: FocusRequester,
    onSubmit: () -> Unit,
    modifier: Modifier,
) {
    val tokens = BlinkTheme.tokens
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = tokens.spaceL, vertical = tokens.spaceS)
                .focusRequester(focusRequester),
        placeholder = { Text(stringResource(R.string.drawer_search_hint)) },
        singleLine = true,
        shape = MaterialTheme.shapes.extraLarge,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { onSubmit() }),
    )
}

/** Best match sits right above the search box, where the thumb already is. */
@Composable
private fun Results(
    state: DrawerUiState,
    menu: AppMenuHandler,
    onAction: (DrawerAction) -> Unit,
) {
    LazyColumn(modifier = Modifier.fillMaxSize(), reverseLayout = true) {
        items(state.results, key = ::resultKey) { result ->
            when (result) {
                is SearchResult.AppResult -> AppRow(result.app, menu)
                is SearchResult.ShortcutResult -> ShortcutRow(result, onAction)
                is SearchResult.ContactResult -> ContactRow(result.contact, state, onAction)
                is SearchResult.CallNumber ->
                    ActionRow(stringResource(R.string.search_call_number, BidiFormatter.getInstance().unicodeWrap(result.number))) {
                        onAction(DrawerAction.CallNumber(result.number))
                    }
            }
        }
    }
}

private fun resultKey(result: SearchResult): String =
    when (result) {
        is SearchResult.AppResult -> "a:" + result.app.key.flatten()
        is SearchResult.ShortcutResult -> "s:" + result.shortcut.key.flatten()
        is SearchResult.ContactResult -> "c:" + result.contact.lookupKey
        is SearchResult.CallNumber -> "n:" + result.number
    }

@Composable
private fun ShortcutRow(
    result: SearchResult.ShortcutResult,
    onAction: (DrawerAction) -> Unit,
) {
    val tokens = BlinkTheme.tokens
    val tracker = rememberLaunchOriginTracker()
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onAction(DrawerAction.LaunchShortcut(result.shortcut, tracker.origin())) }
            .padding(horizontal = tokens.spaceL, vertical = tokens.spaceS),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ShortcutIcon(result.shortcut.key, tokens.iconS, Modifier.trackLaunchOrigin(tracker))
        Spacer(Modifier.width(tokens.spaceM))
        Column {
            Text(result.shortcut.shortLabel, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (result.appLabel.isNotEmpty()) {
                Text(result.appLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Contact: tap repeats the last action for that person; chips for call, message and messenger. */
@Composable
private fun ContactRow(
    contact: Contact,
    state: DrawerUiState,
    onAction: (DrawerAction) -> Unit,
) {
    val tokens = BlinkTheme.tokens
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onAction(DrawerAction.ContactTap(contact)) }
            .padding(horizontal = tokens.spaceL, vertical = tokens.spaceS),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(tokens.iconS).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(contact.name.take(1).uppercase(), color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
        Spacer(Modifier.width(tokens.spaceM))
        Column(Modifier.weight(1f)) {
            Text(contact.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            contact.phones.firstOrNull()?.let {
                Text(BidiFormatter.getInstance().unicodeWrap(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (contact.phones.isNotEmpty()) {
            AssistChip(onClick = { onAction(DrawerAction.ContactCall(contact)) }, label = { Text(stringResource(R.string.contact_call)) })
            Spacer(Modifier.width(tokens.spaceXs))
            AssistChip(onClick = { onAction(DrawerAction.ContactMessage(contact)) }, label = { Text(stringResource(R.string.contact_message)) })
        }
        contact.messengers.firstOrNull()?.let { handle ->
            val appKey = state.messengerApps[handle.messenger]
            if (appKey != null) {
                Spacer(Modifier.width(tokens.spaceXs))
                AppIcon(
                    appKey,
                    32.dp,
                    Modifier.clip(CircleShape).clickable { onAction(DrawerAction.ContactMessenger(contact, handle)) },
                )
            }
        }
    }
}

@Composable
private fun NoResults(
    query: String,
    onAction: (DrawerAction) -> Unit,
) {
    val wrapped = remember(query) { BidiFormatter.getInstance().unicodeWrap(query.trim()) }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Bottom) {
        ActionRow(stringResource(R.string.drawer_search_play, wrapped)) { onAction(DrawerAction.SearchPlayStore) }
        ActionRow(stringResource(R.string.drawer_search_web, wrapped)) { onAction(DrawerAction.SearchWeb) }
    }
}

@Composable
private fun ActionRow(
    text: String,
    onClick: () -> Unit,
) {
    val tokens = BlinkTheme.tokens
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = tokens.spaceL, vertical = tokens.spaceL),
    )
}

/** A–Z list with headers per script and a fast-scroll rail; a Work tab when a work profile exists. */
@Composable
private fun AllApps(
    state: DrawerUiState,
    menu: AppMenuHandler,
    onAction: (DrawerAction) -> Unit,
) {
    var workTab by rememberSaveable { mutableStateOf(false) }
    val work = state.work
    Column(Modifier.fillMaxSize()) {
        if (work != null) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = BlinkTheme.tokens.spaceL)) {
                SegmentedButton(selected = !workTab, onClick = { workTab = false }, shape = SegmentedButtonDefaults.itemShape(0, 2)) {
                    Text(stringResource(R.string.drawer_personal))
                }
                SegmentedButton(selected = workTab, onClick = { workTab = true }, shape = SegmentedButtonDefaults.itemShape(1, 2)) {
                    Text(stringResource(R.string.drawer_work))
                }
            }
        }
        if (work != null && workTab) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = BlinkTheme.tokens.spaceL, vertical = BlinkTheme.tokens.spaceS),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.drawer_work_apps_on), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Switch(checked = !work.paused, onCheckedChange = { on -> onAction(DrawerAction.SetWorkPaused(!on)) })
            }
            if (work.paused) {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.drawer_work_paused), style = MaterialTheme.typography.bodyLarge)
                    FilledTonalButton(onClick = { onAction(DrawerAction.SetWorkPaused(false)) }, modifier = Modifier.padding(top = 12.dp)) {
                        Text(stringResource(R.string.drawer_work_resume))
                    }
                }
            } else {
                SectionList(state.workSections, menu)
            }
        } else {
            SectionList(state.sections, menu)
        }
    }
}

@Composable
private fun SectionList(
    sections: ImmutableList<DrawerSection>,
    menu: AppMenuHandler,
) {
    val listState = rememberLazyListState()
    val headerPositions =
        remember(sections) {
            var position = 0
            sections.map { section -> position.also { position += section.apps.size + 1 } }
        }
    Row(Modifier.fillMaxSize()) {
        LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxHeight()) {
            sections.forEach { section ->
                item(key = "header-${section.index}", contentType = "header") {
                    Text(
                        text = section.index.letter,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = BlinkTheme.tokens.spaceL, top = BlinkTheme.tokens.spaceM),
                    )
                }
                items(section.apps, key = { it.key.flatten() }, contentType = { "app" }) { app -> AppRow(app, menu) }
            }
        }
        val scope = rememberCoroutineScope()
        FastScrollRail(
            letters = remember(sections) { sections.map { it.index.letter } },
            onSelect = { i -> scope.launch { listState.scrollToItem(headerPositions[i]) } },
        )
    }
}

@Composable
private fun FastScrollRail(
    letters: List<String>,
    onSelect: (Int) -> Unit,
) {
    if (letters.isEmpty()) return
    val haptics = LocalHapticFeedback.current
    var last by remember { mutableIntStateOf(-1) }
    fun select(
        y: Float,
        height: Int,
    ) {
        val i = (y / height * letters.size).toInt().coerceIn(0, letters.lastIndex)
        if (i != last) {
            last = i
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            onSelect(i)
        }
    }
    Column(
        modifier =
            Modifier
                .fillMaxHeight()
                .width(28.dp)
                .padding(vertical = BlinkTheme.tokens.spaceS)
                .pointerInput(letters) {
                    detectTapGestures { select(it.y, size.height) }
                }.pointerInput(letters) {
                    detectVerticalDragGestures(
                        onDragStart = { select(it.y, size.height) },
                        onDragEnd = { last = -1 },
                        onDragCancel = { last = -1 },
                    ) { change, _ -> select(change.position.y, size.height) }
                },
        verticalArrangement = Arrangement.SpaceEvenly,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        letters.forEach { Text(it, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppRow(
    app: App,
    menu: AppMenuHandler,
) {
    val tokens = BlinkTheme.tokens
    val tracker = rememberLaunchOriginTracker()
    val haptics = LocalHapticFeedback.current
    var menuOpen by remember { mutableStateOf(false) }
    val state = menu.state
    val onAction = menu.onAction
    val inDock = app.key in state.dockKeys
    val never = app.key.flatten() in state.neverSuggest
    fun item(
        label: Int,
        action: () -> Unit,
    ): @Composable () -> Unit =
        {
            DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = {
                menuOpen = false
                action()
            })
        }
    Box {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        onClick = { onAction(DrawerAction.Launch(app, tracker.origin())) },
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            menuOpen = true
                        },
                    ).padding(horizontal = tokens.spaceL, vertical = tokens.spaceS),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIcon(app.key, tokens.iconS, Modifier.trackLaunchOrigin(tracker))
            Spacer(Modifier.width(tokens.spaceM))
            Text(app.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            item(R.string.menu_add_to_home) { onAction(DrawerAction.AddToHome(app)) }()
            when {
                inDock -> item(R.string.menu_remove_from_dock) { onAction(DrawerAction.RemoveFromDock(app)) }()
                !state.dockFull -> item(R.string.menu_add_to_dock) { onAction(DrawerAction.AddToDock(app)) }()
            }
            item(R.string.menu_rename) { menu.onRename(app) }()
            item(R.string.menu_hide) { onAction(DrawerAction.Hide(app)) }()
            item(if (never) R.string.menu_allow_suggest else R.string.menu_never_suggest) {
                onAction(DrawerAction.SetNeverSuggest(app, !never))
            }()
            item(R.string.menu_app_info) { onAction(DrawerAction.AppInfo(app, tracker.origin())) }()
        }
    }
}

@Composable
private fun RenameDialog(
    app: App,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit,
) {
    var text by remember(app.key) { mutableStateOf(app.label) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.menu_rename)) },
        text = { OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true) },
        confirmButton = {
            TextButton(onClick = {
                onRename(text)
                onDismiss()
            }) { Text(stringResource(R.string.dialog_save)) }
        },
        dismissButton = {
            TextButton(onClick = {
                onRename("")
                onDismiss()
            }) { Text(stringResource(R.string.dialog_reset)) }
        },
    )
}

private const val SHEET_ALPHA = 0.96f
