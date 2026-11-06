package com.blink.launcher.feature.launcher.drawer

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AddToHomeScreen
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Accessibility
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AirplanemodeActive
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeveloperMode
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.Dock
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Nfc
import androidx.compose.material.icons.rounded.Nightlight
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shop
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blink.launcher.core.model.AlphabetRail
import com.blink.launcher.core.model.App
import com.blink.launcher.core.model.AppKey
import com.blink.launcher.core.model.AppShortcut
import com.blink.launcher.core.model.AppsGrid
import com.blink.launcher.core.model.Contact
import com.blink.launcher.core.model.DrawerLayout
import com.blink.launcher.core.model.RailEntry
import com.blink.launcher.core.model.SlotTarget
import com.blink.launcher.core.ui.BlinkTheme
import com.blink.launcher.core.ui.GoogleColors
import com.blink.launcher.feature.launcher.R
import com.blink.launcher.feature.launcher.arc.TargetIcon
import com.blink.launcher.feature.launcher.common.AppIcon
import com.blink.launcher.feature.launcher.common.AppShortcutItems
import com.blink.launcher.feature.launcher.common.ShortcutIcon
import com.blink.launcher.feature.launcher.common.rememberBlinkHaptics
import com.blink.launcher.feature.launcher.common.rememberLaunchOriginTracker
import com.blink.launcher.feature.launcher.common.trackLaunchOrigin
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * The drawer/search sheet, Google style: a rounded sheet, results grouped in cards with the best
 * match right above a pill search bar at the bottom, for one-hand reach.
 * [handleModifier] makes the search bar a drag handle for closing the sheet; [bodyModifier] lets a
 * swipe down on the app list close it too.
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
    bodyModifier: Modifier = Modifier,
    loadPhoto: suspend (String) -> ImageBitmap? = { null },
    onVoice: (() -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
    shortcutsFor: suspend (AppKey) -> List<AppShortcut> = { emptyList() },
    transparent: Boolean = true,
) {
    var renaming by remember { mutableStateOf<App?>(null) }
    val menu = AppMenuHandler(state, onAction, shortcutsFor) { renaming = it }
    Surface(
        // Full screen: the sheet's colour runs behind the status bar; only its content is inset.
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = if (transparent) SHEET_ALPHA else 1f),
        // A translucent color has no matching "on" color, so text would default to black in dark mode.
        contentColor = MaterialTheme.colorScheme.onSurface,
        // Corners come from the caller's draw layer, so they can flatten as the sheet opens.
        shape = RectangleShape,
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            // No grab handle: drag this bar (or the search bar) down to close, like Samsung's drawer.
            DrawerTopBar(state, onAction, onOpenSettings, handleModifier)
            Box(Modifier.weight(1f).then(bodyModifier)) {
                if (query.isBlank()) {
                    Column(Modifier.fillMaxSize()) {
                        if (state.showSuggestions) Suggestions(state.suggestions, onAction, menu)
                        AllApps(state, menu, onAction)
                    }
                } else {
                    Results(state, query, menu, onAction, loadPhoto)
                }
            }
            SearchBar(
                query = query,
                onQueryChange = onQueryChange,
                focusRequester = focusRequester,
                onSubmit = { onAction(DrawerAction.LaunchTopResult) },
                onVoice = onVoice,
                modifier = handleModifier.navigationBarsPadding().imePadding(),
            )
        }
    }
    renaming?.let { app ->
        RenameDialog(app, onDismiss = { renaming = null }) { onAction(DrawerAction.Rename(app, it)) }
    }
}

/** Shared long-press menu wiring for app rows. */
private class AppMenuHandler(
    val state: DrawerUiState,
    val onAction: (DrawerAction) -> Unit,
    val shortcutsFor: suspend (AppKey) -> List<AppShortcut>,
    val onRename: (App) -> Unit,
)

/** The drawer's top bar: just a ⋮ menu (settings, layout, suggestions, keyboard), as on One UI. */
@Composable
private fun DrawerTopBar(
    state: DrawerUiState,
    onAction: (DrawerAction) -> Unit,
    onOpenSettings: (() -> Unit)?,
    dragModifier: Modifier,
) {
    var open by remember { mutableStateOf(false) }
    Box(
        Modifier.fillMaxWidth().then(dragModifier).padding(horizontal = BlinkTheme.tokens.spaceXs),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Box {
            IconButton(onClick = { open = true }) {
                Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.drawer_more))
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                if (onOpenSettings != null) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.edit_settings)) },
                        leadingIcon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                        onClick = {
                            open = false
                            onOpenSettings()
                        },
                    )
                    HorizontalDivider()
                }
                DrawerLayout.entries.forEach { layout ->
                    val selected = state.layout == layout
                    DropdownMenuItem(
                        text = { Text(stringResource(layout.labelRes())) },
                        leadingIcon = {
                            Icon(
                                when (layout) {
                                    DrawerLayout.List -> Icons.AutoMirrored.Rounded.List
                                    DrawerLayout.Grid -> Icons.Rounded.GridView
                                    DrawerLayout.Pages -> Icons.Rounded.ViewCarousel
                                },
                                contentDescription = null,
                            )
                        },
                        trailingIcon = { if (selected) Icon(Icons.Rounded.Check, contentDescription = null) },
                        onClick = {
                            open = false
                            onAction(DrawerAction.SetLayout(layout))
                        },
                    )
                }
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.drawer_suggested_toggle)) },
                    leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) },
                    trailingIcon = { Checkbox(checked = state.showSuggestions, onCheckedChange = null) },
                    onClick = {
                        open = false
                        onAction(DrawerAction.SetSuggestions(!state.showSuggestions))
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.settings_keyboard_on_open)) },
                    leadingIcon = { Icon(Icons.Rounded.Keyboard, contentDescription = null) },
                    trailingIcon = { Checkbox(checked = state.keyboardOnOpen, onCheckedChange = null) },
                    onClick = {
                        open = false
                        onAction(DrawerAction.SetKeyboardOnOpen(!state.keyboardOnOpen))
                    },
                )
            }
        }
    }
}

private fun DrawerLayout.labelRes(): Int =
    when (this) {
        DrawerLayout.List -> R.string.layout_list
        DrawerLayout.Grid -> R.string.layout_grid
        DrawerLayout.Pages -> R.string.layout_pages
    }

/** Filled pill search bar, Google style: no outline, search icon in the primary color. */
@Composable
private fun SearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    focusRequester: FocusRequester,
    onSubmit: () -> Unit,
    onVoice: (() -> Unit)?,
    modifier: Modifier,
) {
    val tokens = BlinkTheme.tokens
    TextField(
        value = query,
        onValueChange = onQueryChange,
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = tokens.spaceL, vertical = tokens.spaceM)
                .height(56.dp)
                .focusRequester(focusRequester),
        placeholder = { Text(stringResource(R.string.drawer_search_hint)) },
        leadingIcon = {
            Icon(
                Icons.Rounded.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.search_clear))
                }
            } else if (onVoice != null) {
                IconButton(onClick = onVoice) {
                    Icon(Icons.Rounded.Mic, contentDescription = stringResource(R.string.voice_title))
                }
            }
        },
        singleLine = true,
        shape = CircleShape,
        colors =
            TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
            ),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { onSubmit() }),
    )
}

/** A rounded group of results with an optional small title. */
@Composable
private fun ResultCard(
    title: Int?,
    content: @Composable () -> Unit,
) {
    Card(
        modifier =
            Modifier.fillMaxWidth().padding(
                horizontal = BlinkTheme.tokens.spaceM,
                vertical = BlinkTheme.tokens.spaceXs,
            ),
        shape = MaterialTheme.shapes.large,
        colors =
            CardDefaults.cardColors(
                containerColor =
                    if (title == R.string.search_best_match) {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    } else {
                        MaterialTheme.colorScheme.surfaceContainer
                    },
            ),
        border =
            if (title == R.string.search_best_match) {
                BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
            } else {
                null
            },
    ) {
        Column(Modifier.padding(vertical = BlinkTheme.tokens.spaceS)) {
            if (title != null) {
                Text(
                    stringResource(title),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier =
                        Modifier.padding(
                            horizontal = BlinkTheme.tokens.spaceL,
                            vertical = BlinkTheme.tokens.spaceXs,
                        ),
                )
            }
            content()
        }
    }
}

/** The arc's predictions as a row before you type: often the app is already there. */
@Composable
private fun Suggestions(
    targets: ImmutableList<SlotTarget>,
    onAction: (DrawerAction) -> Unit,
    menu: AppMenuHandler,
) {
    if (targets.isEmpty()) return
    ResultCard(R.string.drawer_suggested) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = BlinkTheme.tokens.spaceS),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            targets.forEach { target ->
                key(target.id) {
                    if (target is SlotTarget.AppTarget) {
                        AppGridTile(target.app, menu, Modifier.width(TILE_WIDTH))
                    } else {
                        IconTile(target) { origin -> onAction(DrawerAction.LaunchTarget(target, origin)) }
                    }
                }
            }
        }
    }
}

/** Icon over a one-line label, for the suggestions and the apps grid. */
@Composable
private fun IconTile(
    target: SlotTarget,
    onClick: (com.blink.launcher.core.data.launch.LaunchOrigin?) -> Unit,
) {
    val tracker = rememberLaunchOriginTracker()
    Column(
        Modifier
            .width(TILE_WIDTH)
            .clip(MaterialTheme.shapes.medium)
            .clickable { onClick(tracker.origin()) }
            .padding(vertical = BlinkTheme.tokens.spaceS),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TargetIcon(target, BlinkTheme.tokens.iconM, Modifier.trackLaunchOrigin(tracker))
        Text(
            target.label,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp, start = 2.dp, end = 2.dp),
        )
    }
}

/**
 * Results in cards; with reverse layout the first card (the best match) sits right above the
 * search bar, where the thumb already is.
 */
@Composable
private fun Results(
    state: DrawerUiState,
    query: String,
    menu: AppMenuHandler,
    onAction: (DrawerAction) -> Unit,
    loadPhoto: suspend (String) -> ImageBitmap?,
) {
    val results = state.results
    val best = results.firstOrNull()
    val apps = results.filterIsInstance<SearchResult.AppResult>().filter { it != best }
    val shortcuts = results.filterIsInstance<SearchResult.ShortcutResult>().filter { it != best }
    val settings = results.filterIsInstance<SearchResult.SettingResult>().filter { it != best }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        reverseLayout = true,
        contentPadding = PaddingValues(vertical = BlinkTheme.tokens.spaceS),
    ) {
        if (best == null && state.contacts.isEmpty()) {
            item(key = "empty") {
                ResultCard(null) {
                    Text(
                        stringResource(R.string.search_no_local_results),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = BlinkTheme.tokens.spaceL, vertical = BlinkTheme.tokens.spaceS),
                    )
                }
            }
        }
        if (best != null) item(key = "best") { BestMatch(best, state, menu, onAction) }
        if (apps.isNotEmpty()) {
            item(key = "apps") {
                ResultCard(R.string.search_section_apps) {
                    FlowRow(
                        Modifier.fillMaxWidth().padding(horizontal = BlinkTheme.tokens.spaceS),
                        horizontalArrangement = Arrangement.spacedBy(BlinkTheme.tokens.spaceS),
                        verticalArrangement = Arrangement.spacedBy(BlinkTheme.tokens.spaceS),
                    ) {
                        apps.take(MAX_APP_TILES).forEach { r ->
                            key(r.app.key) {
                                IconTile(
                                    SlotTarget.AppTarget(r.app),
                                ) { origin -> onAction(DrawerAction.Launch(r.app, origin)) }
                            }
                        }
                    }
                }
            }
        }
        if (state.contactsPermissionNeeded) item(key = "contacts-prompt") { ContactsPrompt(onAction) }
        if (state.contacts.isNotEmpty()) {
            item(key = "contacts") {
                ResultCard(R.string.search_section_contacts) {
                    state.contacts.forEach { c -> key(c.lookupKey) { ContactRow(c, state, onAction, loadPhoto) } }
                }
            }
        }
        if (shortcuts.isNotEmpty()) {
            item(key = "shortcuts") {
                ResultCard(R.string.search_section_shortcuts) {
                    shortcuts.forEach { s ->
                        key(s.shortcut.key) { ShortcutRow(s, onAction) }
                    }
                }
            }
        }
        if (settings.isNotEmpty()) {
            item(key = "settings") {
                ResultCard(R.string.search_section_settings) {
                    settings.forEach { s ->
                        key(s.link.id) {
                            ActionRow(
                                s.link.label,
                                settingIcon(s.link.id),
                                GoogleColors.Blue,
                                subtitle = if (s.link.panel) stringResource(R.string.search_setting_panel) else null,
                            ) { onAction(DrawerAction.OpenSetting(s.link)) }
                        }
                    }
                }
            }
        }
        item(key = "web") { WebActions(query, onAction) }
    }
}

/** Contacts in search needs one permission: ask right where it is useful. */
@Composable
private fun ContactsPrompt(onAction: (DrawerAction) -> Unit) {
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            onAction(DrawerAction.ContactsPermissionResult(granted))
        }
    ResultCard(R.string.search_section_contacts) {
        Text(
            stringResource(R.string.contacts_prompt),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = BlinkTheme.tokens.spaceL),
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = BlinkTheme.tokens.spaceS), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { onAction(DrawerAction.DismissContactsPrompt) }) { Text(stringResource(R.string.usage_reask_no)) }
            FilledTonalButton(
                onClick = { launcher.launch(Manifest.permission.READ_CONTACTS) },
            ) { Text(stringResource(R.string.usage_reask_yes)) }
        }
    }
}

/** The top result, large, with the app's own shortcuts as one-tap chips. */
@Composable
private fun BestMatch(
    best: SearchResult,
    state: DrawerUiState,
    menu: AppMenuHandler,
    onAction: (DrawerAction) -> Unit,
) {
    ResultCard(R.string.search_best_match) {
        when (best) {
            is SearchResult.AppResult -> {
                AppRow(best.app, menu, large = true)
                // The app's own shortcuts, then its system pages: one tap to exactly where you want to go.
                FlowRow(
                    Modifier.fillMaxWidth().padding(horizontal = BlinkTheme.tokens.spaceL),
                    horizontalArrangement = Arrangement.spacedBy(BlinkTheme.tokens.spaceS),
                ) {
                    state.topActions.forEach { action -> key(action.key) { ActionChip(action, onAction) } }
                    SystemChip(Icons.Rounded.Info, R.string.menu_app_info) { onAction(DrawerAction.AppInfo(best.app, null)) }
                    SystemChip(
                        Icons.Rounded.Notifications,
                        R.string.chip_notifications,
                    ) { onAction(DrawerAction.AppNotifications(best.app)) }
                }
            }

            is SearchResult.ShortcutResult -> {
                ShortcutRow(best, onAction)
            }

            is SearchResult.SettingResult -> {
                ActionRow(
                    best.link.label,
                    settingIcon(best.link.id),
                    GoogleColors.Blue,
                    subtitle = if (best.link.panel) stringResource(R.string.search_setting_panel) else null,
                ) { onAction(DrawerAction.OpenSetting(best.link)) }
            }

            is SearchResult.CallNumber -> {
                ActionRow(
                    stringResource(R.string.search_call_number, ltr(best.number)),
                    Icons.Rounded.Call,
                    GoogleColors.Green,
                ) { onAction(DrawerAction.CallNumber(best.number)) }
            }
        }
    }
}

@Composable
private fun ActionChip(
    shortcut: AppShortcut,
    onAction: (DrawerAction) -> Unit,
) {
    val tracker = rememberLaunchOriginTracker()
    AssistChip(
        onClick = { onAction(DrawerAction.LaunchShortcut(shortcut, tracker.origin())) },
        label = { Text(shortcut.shortLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { ShortcutIcon(shortcut.key, AssistChipDefaults.IconSize, Modifier.trackLaunchOrigin(tracker)) },
        shape = CircleShape,
    )
}

@Composable
private fun WebActions(
    query: String,
    onAction: (DrawerAction) -> Unit,
) {
    val wrapped = remember(query) { isolate(query.trim()) }
    ResultCard(null) {
        ActionRow(stringResource(R.string.drawer_search_web, wrapped), Icons.Rounded.TravelExplore, GoogleColors.Blue) {
            onAction(DrawerAction.SearchWeb)
        }
        ActionRow(stringResource(R.string.drawer_search_play, wrapped), Icons.Rounded.Shop, GoogleColors.Green) {
            onAction(DrawerAction.SearchPlayStore)
        }
    }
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
            .padding(horizontal = tokens.spaceS)
            .clip(MaterialTheme.shapes.medium)
            .clickable { onAction(DrawerAction.LaunchShortcut(result.shortcut, tracker.origin())) }
            .padding(horizontal = tokens.spaceS, vertical = tokens.spaceS),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ShortcutIcon(result.shortcut.key, tokens.iconS, Modifier.trackLaunchOrigin(tracker))
        Spacer(Modifier.width(tokens.spaceM))
        Column {
            Text(
                result.shortcut.shortLabel,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (result.appLabel.isNotEmpty()) {
                Text(
                    result.appLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Contact: photo or a colored initial, tap repeats the last action; call, SMS and messenger buttons. */
@Composable
private fun ContactRow(
    contact: Contact,
    state: DrawerUiState,
    onAction: (DrawerAction) -> Unit,
    loadPhoto: suspend (String) -> ImageBitmap?,
) {
    val tokens = BlinkTheme.tokens
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = tokens.spaceS)
            .clip(MaterialTheme.shapes.medium)
            .clickable { onAction(DrawerAction.ContactTap(contact)) }
            .padding(horizontal = tokens.spaceS, vertical = tokens.spaceS),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ContactAvatar(contact, loadPhoto)
        Spacer(Modifier.width(tokens.spaceM))
        Column(Modifier.weight(1f)) {
            Text(
                contact.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            contact.phones.firstOrNull()?.let {
                Text(
                    ltr(it),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (contact.phones.isNotEmpty()) {
            FilledTonalIconButton(onClick = { onAction(DrawerAction.ContactCall(contact)) }) {
                Icon(Icons.Rounded.Call, contentDescription = stringResource(R.string.contact_call))
            }
            FilledTonalIconButton(onClick = { onAction(DrawerAction.ContactMessage(contact)) }) {
                Icon(Icons.Rounded.Sms, contentDescription = stringResource(R.string.contact_message))
            }
        }
        contact.messengers.firstOrNull()?.let { handle ->
            val appKey = state.messengerApps[handle.messenger]
            if (appKey != null) {
                IconButton(onClick = { onAction(DrawerAction.ContactMessenger(contact, handle)) }) {
                    AppIcon(appKey, 32.dp)
                }
            }
        }
    }
}

@Composable
private fun ContactAvatar(
    contact: Contact,
    loadPhoto: suspend (String) -> ImageBitmap?,
) {
    val size = BlinkTheme.tokens.iconS
    val photo by produceState<ImageBitmap?>(null, contact.photoUri) { value = contact.photoUri?.let { loadPhoto(it) } }
    val image = photo
    if (image != null) {
        Image(
            image,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size).clip(CircleShape),
        )
    } else {
        Box(
            Modifier.size(size).clip(CircleShape).background(GoogleColors.accentFor(contact.lookupKey)),
            contentAlignment = Alignment.Center,
        ) {
            Text(contact.name.take(1).uppercase(), color = Color.White, style = MaterialTheme.typography.titleMedium)
        }
    }
}

/** A row with a tinted round icon, for settings pages, web search and calling a number. */
@Composable
private fun ActionRow(
    text: String,
    icon: ImageVector,
    tint: Color,
    subtitle: String? = null,
    onClick: () -> Unit,
) {
    val tokens = BlinkTheme.tokens
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = tokens.spaceS)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(horizontal = tokens.spaceS, vertical = tokens.spaceS),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(tokens.iconS).clip(CircleShape).background(tint.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = tint)
        }
        Spacer(Modifier.width(tokens.spaceM))
        Column {
            Text(text = text, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun SystemChip(
    icon: ImageVector,
    label: Int,
    onClick: () -> Unit,
) {
    AssistChip(
        onClick = onClick,
        label = { Text(stringResource(label)) },
        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
        shape = CircleShape,
    )
}

/** An icon that says what the setting is, like the Settings app's own. */
private fun settingIcon(id: String): ImageVector =
    when (id) {
        "internet", "mobile", "data_usage" -> Icons.Rounded.SignalCellularAlt
        "wifi" -> Icons.Rounded.Wifi
        "volume", "sound" -> Icons.AutoMirrored.Rounded.VolumeUp
        "nfc" -> Icons.Rounded.Nfc
        "bluetooth" -> Icons.Rounded.Bluetooth
        "hotspot" -> Icons.Rounded.WifiTethering
        "airplane" -> Icons.Rounded.AirplanemodeActive
        "vpn" -> Icons.Rounded.VpnKey
        "cast" -> Icons.Rounded.Cast
        "display" -> Icons.Rounded.BrightnessMedium
        "dark_mode" -> Icons.Rounded.DarkMode
        "night_light" -> Icons.Rounded.Nightlight
        "font_size" -> Icons.Rounded.FormatSize
        "wallpaper" -> Icons.Rounded.Wallpaper
        "dnd" -> Icons.Rounded.DoNotDisturbOn
        "notifications" -> Icons.Rounded.Notifications
        "battery", "battery_saver" -> Icons.Rounded.BatteryStd
        "storage" -> Icons.Rounded.Storage
        "apps", "default_apps" -> Icons.Rounded.Apps
        "home_app" -> Icons.Rounded.Home
        "location" -> Icons.Rounded.LocationOn
        "security" -> Icons.Rounded.Security
        "privacy" -> Icons.Rounded.PrivacyTip
        "accounts" -> Icons.Rounded.AccountCircle
        "date" -> Icons.Rounded.Schedule
        "language" -> Icons.Rounded.Language
        "keyboard" -> Icons.Rounded.Keyboard
        "accessibility" -> Icons.Rounded.Accessibility
        "print" -> Icons.Rounded.Print
        "update" -> Icons.Rounded.SystemUpdate
        "about" -> Icons.Rounded.PhoneAndroid
        "developer" -> Icons.Rounded.DeveloperMode
        else -> Icons.Rounded.Settings
    }

private enum class DrawerTab { Personal, Work, Private }

/** A–Z list with headers per script and a fast-scroll rail; Work and Private tabs when those profiles exist. */
@Composable
private fun AllApps(
    state: DrawerUiState,
    menu: AppMenuHandler,
    onAction: (DrawerAction) -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(DrawerTab.Personal) }
    val tabs =
        listOfNotNull(
            DrawerTab.Personal,
            DrawerTab.Work.takeIf { state.work != null },
            DrawerTab.Private.takeIf {
                state.privateSpace !=
                    null
            },
        )
    if (tab !in tabs) tab = DrawerTab.Personal
    Column(Modifier.fillMaxSize()) {
        if (tabs.size > 1) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = BlinkTheme.tokens.spaceL)) {
                tabs.forEachIndexed { i, t ->
                    SegmentedButton(
                        selected = tab == t,
                        onClick = { tab = t },
                        shape = SegmentedButtonDefaults.itemShape(i, tabs.size),
                        icon = {
                            Icon(
                                when (t) {
                                    DrawerTab.Personal -> Icons.Rounded.Person
                                    DrawerTab.Work -> Icons.Rounded.Work
                                    DrawerTab.Private -> Icons.Rounded.Lock
                                },
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                    ) {
                        Text(
                            stringResource(
                                when (t) {
                                    DrawerTab.Personal -> R.string.drawer_personal
                                    DrawerTab.Work -> R.string.drawer_work
                                    DrawerTab.Private -> R.string.drawer_private
                                },
                            ),
                        )
                    }
                }
            }
        }
        when (tab) {
            DrawerTab.Personal -> {
                AppsBody(state.sections, menu)
            }

            DrawerTab.Work -> {
                val work = state.work ?: return@Column
                ProfileToggle(
                    R.string.drawer_work_apps_on,
                    on = !work.paused,
                ) { onAction(DrawerAction.SetWorkPaused(!it)) }
                if (work.paused) {
                    Paused(
                        R.string.drawer_work_paused,
                        R.string.drawer_work_resume,
                    ) { onAction(DrawerAction.SetWorkPaused(false)) }
                } else {
                    AppsBody(state.workSections, menu)
                }
            }

            DrawerTab.Private -> {
                val space = state.privateSpace ?: return@Column
                ProfileToggle(
                    R.string.drawer_private_unlocked,
                    on = !space.paused,
                ) { onAction(DrawerAction.SetPrivateLocked(!it)) }
                if (space.paused) {
                    Paused(R.string.drawer_private_locked, R.string.drawer_private_unlock) {
                        onAction(DrawerAction.SetPrivateLocked(false))
                    }
                } else {
                    AppsBody(state.privateSections, menu)
                }
            }
        }
    }
}

@Composable
private fun ProfileToggle(
    label: Int,
    on: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = BlinkTheme.tokens.spaceL, vertical = BlinkTheme.tokens.spaceS),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = on, onCheckedChange = onChange)
    }
}

@Composable
private fun Paused(
    message: Int,
    action: Int,
    onClick: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(message), style = MaterialTheme.typography.bodyLarge)
        FilledTonalButton(onClick = onClick, modifier = Modifier.padding(top = 12.dp)) { Text(stringResource(action)) }
    }
}

/** Settings → Home → App drawer decides the layout: list, grid, or left/right pages. */
@Composable
private fun AppsBody(
    sections: ImmutableList<DrawerSection>,
    menu: AppMenuHandler,
) {
    when (menu.state.layout) {
        DrawerLayout.List -> SectionList(sections, menu)
        DrawerLayout.Grid -> SectionGrid(sections, menu, menu.state.grid.columns)
        DrawerLayout.Pages -> AppPages(sections, menu, menu.state.grid)
    }
}

/** Index of each section's header in a list that puts a header before each section's apps. */
private fun headerPositions(sections: List<DrawerSection>): List<Int> {
    var position = 0
    return sections.map { section -> position.also { position += section.apps.size + 1 } }
}

@Composable
private fun SectionList(
    sections: ImmutableList<DrawerSection>,
    menu: AppMenuHandler,
) {
    val listState = rememberLazyListState()
    val positions = remember(sections) { headerPositions(sections) }
    WithFastScroll(sections, onJump = { listState.scrollToItem(positions[it]) }) { modifier ->
        LazyColumn(state = listState, modifier = modifier, contentPadding = PaddingValues(bottom = BlinkTheme.tokens.spaceS)) {
            sections.forEach { section ->
                item(key = "header-${section.index}", contentType = "header") { SectionHeader(section) }
                items(section.apps, key = { it.key.flatten() }, contentType = { "app" }) { app -> AppRow(app, menu) }
            }
        }
    }
}

/** Icons in rows of [columns], letter headers across the full width, the same fast-scroll rail. */
@Composable
private fun SectionGrid(
    sections: ImmutableList<DrawerSection>,
    menu: AppMenuHandler,
    columns: Int,
) {
    val gridState = rememberLazyGridState()
    val positions = remember(sections) { headerPositions(sections) }
    WithFastScroll(sections, onJump = { gridState.scrollToItem(positions[it]) }) { modifier ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = gridState,
            modifier = modifier.padding(horizontal = BlinkTheme.tokens.spaceXs),
            contentPadding = PaddingValues(bottom = BlinkTheme.tokens.spaceS),
        ) {
            sections.forEach { section ->
                item(key = "header-${section.index}", span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
                    SectionHeader(section)
                }
                items(section.apps, key = { it.key.flatten() }, contentType = { "app" }) { app -> AppGridTile(app, menu) }
            }
        }
    }
}

/**
 * Samsung-style pages: A–Z icons in a fixed [grid], swiped left and right (mirrored in RTL), with
 * page dots. No letters or rail: you browse by page.
 */
@Composable
private fun AppPages(
    sections: ImmutableList<DrawerSection>,
    menu: AppMenuHandler,
    grid: AppsGrid,
) {
    val pages = remember(sections, grid) { sections.flatMap { it.apps }.chunked(grid.columns * grid.rows) }
    if (pages.isEmpty()) return
    val pager = rememberPagerState { pages.size }
    Column(Modifier.fillMaxSize()) {
        HorizontalPager(state = pager, modifier = Modifier.weight(1f), key = { it }) { page ->
            BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = BlinkTheme.tokens.spaceS)) {
                // Icons shrink to fit the row, so the name under each one always shows, whatever
                // the grid size and screen height.
                val iconSize = (maxHeight / grid.rows - TILE_LABEL - TILE_PADDING).coerceIn(MIN_PAGE_ICON, BlinkTheme.tokens.iconM)
                Column(Modifier.fillMaxSize()) {
                    pages[page].chunked(grid.columns).forEach { row ->
                        Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            row.forEach { app -> key(app.key) { AppGridTile(app, menu, Modifier.weight(1f), iconSize, compact = true) } }
                            repeat(grid.columns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    // Keep rows the same height on a short last page.
                    repeat(grid.rows - (pages[page].size + grid.columns - 1) / grid.columns) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        if (pages.size > 1) {
            Row(
                Modifier.fillMaxWidth().padding(vertical = BlinkTheme.tokens.spaceS),
                horizontalArrangement = Arrangement.Center,
            ) {
                repeat(pages.size) { i ->
                    val current = i == pager.currentPage
                    Box(
                        Modifier
                            .padding(horizontal = 3.dp)
                            .size(if (current) 8.dp else 6.dp)
                            .clip(CircleShape)
                            .background(
                                if (current) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                        alpha = DIMMED,
                                    )
                                },
                            ),
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(section: DrawerSection) {
    Text(
        text = section.index.letter,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = BlinkTheme.tokens.spaceL, top = BlinkTheme.tokens.spaceM, bottom = BlinkTheme.tokens.spaceXs),
    )
}

/** A list or grid with the A–Z rail at its end edge and the big letter bubble while scrubbing. */
@Composable
private fun WithFastScroll(
    sections: ImmutableList<DrawerSection>,
    onJump: suspend (Int) -> Unit,
    content: @Composable (Modifier) -> Unit,
) {
    val rail = remember(sections) { AlphabetRail.build(sections.map { it.index }) }
    var bubble by remember { mutableStateOf<String?>(null) }
    var bubbleY by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxSize()) {
            content(Modifier.weight(1f).fillMaxHeight())
            FastScrollRail(
                entries = rail,
                onSelect = { entry, y ->
                    bubble = entry.letter
                    bubbleY = y
                    scope.launch { onJump(entry.section) }
                },
                onRelease = { bubble = null },
            )
        }
        bubble?.let { LetterBubble(it, bubbleY) }
    }
}

/** The big letter next to the finger while scrubbing the rail. */
@Composable
private fun BoxScope.LetterBubble(
    letter: String,
    y: Float,
) {
    val density = LocalDensity.current
    val half = with(density) { (BUBBLE_SIZE / 2).roundToPx() }
    Box(
        Modifier
            .align(Alignment.TopEnd)
            .offset { IntOffset(0, (y.roundToInt() - half).coerceAtLeast(0)) }
            .padding(end = RAIL_WIDTH + BlinkTheme.tokens.spaceM)
            .size(BUBBLE_SIZE)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Text(letter, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

/**
 * Every letter of the alphabet (and the Hebrew alphabet), evenly spaced; letters without apps
 * are dimmed and jump to the next letter that has some. Tap or slide; a tick per letter.
 */
@Composable
private fun FastScrollRail(
    entries: List<RailEntry>,
    onSelect: (RailEntry, Float) -> Unit,
    onRelease: () -> Unit,
) {
    if (entries.isEmpty()) return
    val haptics = rememberBlinkHaptics()
    var last by remember { mutableIntStateOf(-1) }
    var current by remember { mutableIntStateOf(-1) }
    var top by remember { mutableFloatStateOf(0f) }

    fun select(
        y: Float,
        height: Int,
    ) {
        val i = (y / height * entries.size).toInt().coerceIn(0, entries.lastIndex)
        current = i
        if (i != last) {
            last = i
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            onSelect(entries[i], top + y)
        }
    }

    fun release() {
        last = -1
        current = -1
        onRelease()
    }
    Column(
        modifier =
            Modifier
                .fillMaxHeight()
                .width(RAIL_WIDTH)
                .padding(vertical = BlinkTheme.tokens.spaceS)
                .onGloballyPositioned { top = it.positionInParent().y }
                .pointerInput(entries) {
                    detectTapGestures(
                        onPress = {
                            select(it.y, size.height)
                            tryAwaitRelease()
                            release()
                        },
                    )
                }.pointerInput(entries) {
                    detectVerticalDragGestures(
                        onDragStart = { select(it.y, size.height) },
                        onDragEnd = ::release,
                        onDragCancel = ::release,
                    ) { change, _ -> select(change.position.y, size.height) }
                },
        verticalArrangement = Arrangement.SpaceEvenly,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        entries.forEachIndexed { i, entry ->
            Text(
                entry.letter,
                fontSize = 10.sp,
                lineHeight = 10.sp,
                color =
                    when {
                        i == current -> MaterialTheme.colorScheme.primary
                        entry.hasApps -> MaterialTheme.colorScheme.onSurfaceVariant
                        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = DIMMED)
                    },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppRow(
    app: App,
    menu: AppMenuHandler,
    large: Boolean = false,
) {
    val tokens = BlinkTheme.tokens
    val tracker = rememberLaunchOriginTracker()
    val haptics = rememberBlinkHaptics()
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = tokens.spaceS)
                    .clip(MaterialTheme.shapes.medium)
                    .drawerAppGestures(
                        app = app,
                        onTap = { menu.onAction(DrawerAction.Launch(app, tracker.origin())) },
                        onMenu = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            menuOpen = true
                        },
                    ).padding(horizontal = tokens.spaceS, vertical = tokens.spaceS),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIcon(app.key, if (large) tokens.iconM else tokens.iconS, Modifier.trackLaunchOrigin(tracker))
            Spacer(Modifier.width(tokens.spaceM))
            Text(
                app.label,
                style = if (large) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        AppMenu(app, menu, menuOpen, { menuOpen = false }, tracker::origin)
    }
}

/** Icon over its name, for the grid and pages layouts; same tap and long-press menu as a row. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppGridTile(
    app: App,
    menu: AppMenuHandler,
    modifier: Modifier = Modifier,
    iconSize: Dp = BlinkTheme.tokens.iconM,
    compact: Boolean = false,
) {
    val tokens = BlinkTheme.tokens
    val tracker = rememberLaunchOriginTracker()
    val haptics = rememberBlinkHaptics()
    var menuOpen by remember { mutableStateOf(false) }
    Box(modifier, contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .drawerAppGestures(
                    app = app,
                    onTap = { menu.onAction(DrawerAction.Launch(app, tracker.origin())) },
                    onMenu = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuOpen = true
                    },
                ).padding(vertical = if (compact) tokens.spaceXs else tokens.spaceS),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AppIcon(app.key, iconSize, Modifier.trackLaunchOrigin(tracker))
            Text(
                app.label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp, start = 2.dp, end = 2.dp),
            )
        }
        AppMenu(app, menu, menuOpen, { menuOpen = false }, tracker::origin)
    }
}

/** The app's long-press menu: its shortcuts, then home, dock, rename, hide, suggestions, info. */
@Composable
private fun AppMenu(
    app: App,
    menu: AppMenuHandler,
    expanded: Boolean,
    onDismiss: () -> Unit,
    origin: () -> com.blink.launcher.core.data.launch.LaunchOrigin?,
) {
    val state = menu.state
    val onAction = menu.onAction
    val inDock = app.key in state.dockKeys
    val never = app.key.flatten() in state.neverSuggest

    @Composable
    fun item(
        label: Int,
        icon: ImageVector,
        action: () -> Unit,
    ) = DropdownMenuItem(
        text = { Text(stringResource(label)) },
        leadingIcon = { Icon(icon, contentDescription = null) },
        onClick = {
            onDismiss()
            action()
        },
    )
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        AppShortcutItems(app.key, menu.shortcutsFor) { s ->
            onDismiss()
            onAction(DrawerAction.LaunchShortcut(s, origin()))
        }
        item(R.string.menu_add_to_home, Icons.AutoMirrored.Rounded.AddToHomeScreen) { onAction(DrawerAction.AddToHome(app)) }
        when {
            inDock -> item(R.string.menu_remove_from_dock, Icons.Rounded.RemoveCircleOutline) { onAction(DrawerAction.RemoveFromDock(app)) }
            !state.dockFull -> item(R.string.menu_add_to_dock, Icons.Rounded.Dock) { onAction(DrawerAction.AddToDock(app)) }
        }
        item(R.string.menu_rename, Icons.Rounded.Edit) { menu.onRename(app) }
        item(R.string.menu_hide, Icons.Rounded.VisibilityOff) { onAction(DrawerAction.Hide(app)) }
        item(
            if (never) R.string.menu_allow_suggest else R.string.menu_never_suggest,
            if (never) Icons.Rounded.AutoAwesome else Icons.Rounded.Block,
        ) { onAction(DrawerAction.SetNeverSuggest(app, !never)) }
        item(R.string.menu_app_info, Icons.Rounded.Info) { onAction(DrawerAction.AppInfo(app, origin())) }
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
        icon = { AppIcon(app.key, BlinkTheme.tokens.iconS) },
        title = { Text(stringResource(R.string.menu_rename)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                trailingIcon = {
                    // Blank restores the app's own name.
                    IconButton(onClick = {
                        onRename("")
                        onDismiss()
                    }) { Icon(Icons.Rounded.Restore, contentDescription = stringResource(R.string.rename_restore)) }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions =
                    KeyboardActions(onDone = {
                        onRename(text)
                        onDismiss()
                    }),
            )
        },
        confirmButton = {
            TextButton(onClick = {
                onRename(text)
                onDismiss()
            }) { Text(stringResource(R.string.dialog_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) } },
    )
}

private const val SHEET_ALPHA = 0.72f
private val TILE_WIDTH = 76.dp
private const val MAX_APP_TILES = 8
private val RAIL_WIDTH = 24.dp
private val BUBBLE_SIZE = 64.dp
private const val DIMMED = 0.35f

/** Space a page tile needs besides its icon: the one-line name and the padding around both. */
private val TILE_LABEL = 22.dp
private val TILE_PADDING = 14.dp
private val MIN_PAGE_ICON = 32.dp

/**
 * Phone numbers always read left to right, also inside Hebrew text: a left-to-right isolate
 * (LRI … PDI) keeps "+972 50-123-4567" from being reordered by the surrounding direction.
 */
private fun ltr(text: String) = "\u2066$text\u2069"

/** User text inside a sentence: a first-strong isolate takes its direction from the text itself. */
private fun isolate(text: String) = "\u2068$text\u2069"
