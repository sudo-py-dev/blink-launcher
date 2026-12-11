package com.blink.launcher.feature.launcher.settings

import android.Manifest
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.SettingsVoice
import androidx.compose.material.icons.rounded.Shop
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blink.launcher.core.data.crash.CrashLog
import com.blink.launcher.core.data.iconpack.IconPack
import com.blink.launcher.core.data.settings.BlinkSettings
import com.blink.launcher.core.data.system.systemCall
import com.blink.launcher.core.model.App
import com.blink.launcher.core.model.AppsGrid
import com.blink.launcher.core.model.ArcHold
import com.blink.launcher.core.model.AutoOpen
import com.blink.launcher.core.model.DrawerLayout
import com.blink.launcher.core.model.GridPreset
import com.blink.launcher.core.model.HomeButtonAction
import com.blink.launcher.core.model.IconLook
import com.blink.launcher.core.model.IconShape
import com.blink.launcher.core.model.Palette
import com.blink.launcher.core.model.ThemeMode
import com.blink.launcher.core.model.VoiceGender
import com.blink.launcher.core.ui.BlinkTheme
import com.blink.launcher.feature.launcher.R
import com.blink.launcher.feature.launcher.common.AppIcon
import com.blink.launcher.feature.launcher.common.BlinkMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.provider.Settings as SystemSettings

/** Frequently used controls first, with thumb-accessible categories that stay on screen. */
@Composable
fun SettingsScreen(
    vm: SettingsViewModel,
    onBack: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenBugReports: () -> Unit = {},
    onEditHome: () -> Unit = {},
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val settings = s ?: return
    val hidden by vm.hiddenApps.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var category by rememberSaveable { mutableStateOf(SettingsCategory.Launch) }
    var contactsGranted by remember { mutableStateOf(hasContacts(context)) }
    var callsGranted by remember { mutableStateOf(hasPermission(context, Manifest.permission.CALL_PHONE)) }
    var dotsGranted by remember { mutableStateOf(vm.dotsAccessGranted()) }
    var confirmReset by remember { mutableStateOf(false) }
    var learnedOpen by remember { mutableStateOf(false) }
    val contactsPermission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            contactsGranted = granted
            vm.update { it.copy(contactsInSearch = granted) }
            vm.onContactsPermissionResult()
        }
    val callPermission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            callsGranted = granted
            vm.update { it.copy(directCalls = granted) }
        }
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<Int?>(null) }
    var pickPack by remember { mutableStateOf(false) }
    var usageOn by remember { mutableStateOf(vm.usageAccessGranted()) }
    LifecycleResumeEffect(Unit) {
        usageOn = vm.usageAccessGranted()
        contactsGranted = hasContacts(context)
        callsGranted = hasPermission(context, Manifest.permission.CALL_PHONE)
        dotsGranted = vm.dotsAccessGranted()
        onPauseOrDispose { }
    }
    val exportLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri !=
                null
            ) {
                scope.launch {
                    message =
                        if (vm.exportBackup(uri)) R.string.backup_done else R.string.restore_failed
                }
            }
        }
    val importLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri !=
                null
            ) {
                scope.launch {
                    message =
                        if (vm.importBackup(uri)) R.string.restore_done else R.string.restore_failed
                }
            }
        }
    BackHandler(onBack = onBack)

    var installedPacks by remember { mutableStateOf<List<IconPack>>(emptyList()) }
    var bugReports by remember { mutableIntStateOf(0) }
    LaunchedEffect(vm, pickPack) {
        installedPacks = vm.installedIconPacks()
        bugReports = withContext(Dispatchers.IO) { systemCall(0) { CrashLog.entries(context).size } }
    }
    val status =
        SettingsStatus(
            usageOn = usageOn,
            contactsGranted = contactsGranted,
            callsGranted = callsGranted,
            dotsGranted = dotsGranted,
            iconPackLabel = settings.iconPack?.let { pkg -> installedPacks.firstOrNull { it.packageName == pkg }?.label },
            bugReports = bugReports,
        )
    SettingsContent(category, { category = it }, onBack, settings, hidden, status, vm::update) { event ->
        when (event) {
            is SettingsEvent.SetGrid -> {
                vm.setGrid(event.preset)
            }

            is SettingsEvent.Unhide -> {
                vm.unhide(event.app)
            }

            SettingsEvent.OpenStats -> {
                onOpenStats()
            }

            SettingsEvent.OpenLearned -> {
                learnedOpen = true
            }

            SettingsEvent.OpenUsageAccess -> {
                runCatching { context.startActivity(vm.usageAccessIntent()) }
            }

            SettingsEvent.OpenDotsAccess -> {
                runCatching { context.startActivity(vm.dotsAccessIntent()) }
            }

            SettingsEvent.RequestContacts -> {
                contactsPermission.launch(Manifest.permission.READ_CONTACTS)
            }

            SettingsEvent.RequestCalls -> {
                callPermission.launch(Manifest.permission.CALL_PHONE)
            }

            SettingsEvent.PickIconPack -> {
                pickPack = true
            }

            SettingsEvent.ResetLearning -> {
                confirmReset = true
            }

            SettingsEvent.Backup -> {
                systemCall(Unit) { exportLauncher.launch("blink-layout.json") }
            }

            SettingsEvent.Restore -> {
                systemCall(Unit) { importLauncher.launch(arrayOf("application/json")) }
            }

            SettingsEvent.OpenBugReports -> {
                onOpenBugReports()
            }

            SettingsEvent.OpenSpeechSettings -> {
                runCatching { context.startActivity(Intent(SystemSettings.ACTION_VOICE_INPUT_SETTINGS)) }
                    .onFailure { message = R.string.voice_action_failed }
            }

            SettingsEvent.EditHome -> {
                onEditHome()
            }
        }
    }

    message?.let { res ->
        AlertDialog(
            onDismissRequest = { message = null },
            text = { Text(stringResource(res)) },
            confirmButton = { TextButton(onClick = { message = null }) { Text(stringResource(R.string.dialog_ok)) } },
        )
    }
    if (pickPack) {
        IconStyleSheet(
            settings = settings,
            packs = installedPacks,
            preview = vm::iconPreviews,
            onPick = { look, pack ->
                vm.update { it.copy(iconLook = look, themedIcons = false, iconPack = pack) }
                pickPack = false
            },
            onFindMore = {
                runCatching { context.startActivity(vm.findIconPacksIntent()) }
                pickPack = false
            },
            onDismiss = { pickPack = false },
        )
    }
    if (learnedOpen) {
        val learned by vm.learnedApps.collectAsStateWithLifecycle()
        LearnedSheet(
            learned,
            onNeverSuggest = vm::setNeverSuggest,
            onUnpin = vm::unpin,
            onDismiss = { learnedOpen = false },
        )
    }
    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text(stringResource(R.string.settings_reset_learning)) },
            text = { Text(stringResource(R.string.settings_reset_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    vm.resetLearning()
                    confirmReset = false
                }) { Text(stringResource(R.string.dialog_reset)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmReset = false },
                ) { Text(stringResource(R.string.dialog_cancel)) }
            },
        )
    }
}

/** What Settings shows besides [BlinkSettings]: permissions and system state, read by the screen. */
@Immutable
data class SettingsStatus(
    val usageOn: Boolean = false,
    val contactsGranted: Boolean = false,
    val callsGranted: Boolean = false,
    val dotsGranted: Boolean = false,
    val iconPackLabel: String? = null,
    /** How many bug reports are stored on this phone. */
    val bugReports: Int = 0,
)

/** Things Settings asks the screen to do: open system pages, permissions, pickers and dialogs. */
sealed interface SettingsEvent {
    data class SetGrid(
        val preset: GridPreset,
    ) : SettingsEvent

    data class Unhide(
        val app: App,
    ) : SettingsEvent

    data object OpenStats : SettingsEvent

    data object OpenLearned : SettingsEvent

    data object OpenUsageAccess : SettingsEvent

    data object OpenDotsAccess : SettingsEvent

    data object RequestContacts : SettingsEvent

    data object RequestCalls : SettingsEvent

    data object PickIconPack : SettingsEvent

    data object ResetLearning : SettingsEvent

    data object Backup : SettingsEvent

    data object Restore : SettingsEvent

    data object OpenBugReports : SettingsEvent

    data object OpenSpeechSettings : SettingsEvent

    data object EditHome : SettingsEvent
}

/** Stateless Settings: one category at a time, bottom navigation between them. Previewable. */
@Composable
internal fun SettingsContent(
    category: SettingsCategory,
    onCategory: (SettingsCategory) -> Unit,
    onBack: () -> Unit,
    settings: BlinkSettings,
    hidden: List<App>,
    status: SettingsStatus,
    onUpdate: ((BlinkSettings) -> BlinkSettings) -> Unit,
    onEvent: (SettingsEvent) -> Unit,
) {
    var legalDocument by rememberSaveable { mutableStateOf<String?>(null) }
    legalDocument?.let { asset ->
        val title =
            when (asset) {
                "privacy.txt" -> R.string.settings_privacy_policy
                "app-license.txt" -> R.string.settings_app_license
                else -> R.string.settings_third_party
            }
        LegalDocument(title, asset, onDismiss = { legalDocument = null })
    }
    SettingsLayout(category, onCategory, onBack) { shown ->
        Group(R.string.settings_group_launch, visible = shown == SettingsCategory.Launch) {
            DropdownRow(
                R.string.settings_arc_hold,
                ArcHold.entries,
                settings.arcHold,
                label = {
                    stringResource(
                        when (it) {
                            ArcHold.Quick -> R.string.option_quick
                            ArcHold.Normal -> R.string.option_normal
                            ArcHold.Relaxed -> R.string.option_relaxed
                        },
                    )
                },
                icon = Icons.Rounded.PanTool,
                onSelect = { value -> onUpdate { it.copy(arcHold = value) } },
            )
            SwitchRow(
                Icons.Rounded.Vibration,
                R.string.settings_haptics,
                R.string.settings_haptics_hint,
                settings.haptics,
            ) { value ->
                onUpdate { it.copy(haptics = value) }
            }
            SwitchRow(
                Icons.Rounded.SwapHoriz,
                R.string.settings_left_handed,
                R.string.settings_left_handed_hint,
                settings.leftHanded,
            ) { on ->
                onUpdate { it.copy(leftHanded = on) }
            }
            ClickRow(
                Icons.Rounded.QueryStats,
                R.string.settings_usage,
                if (status.usageOn) R.string.settings_usage_on else R.string.settings_usage_off,
            ) { onEvent(SettingsEvent.OpenUsageAccess) }
            ClickRow(
                Icons.Rounded.AutoAwesome,
                R.string.settings_learned,
                R.string.settings_learned_hint,
            ) { onEvent(SettingsEvent.OpenLearned) }
            ClickRow(
                Icons.Rounded.Insights,
                R.string.settings_stats,
                R.string.settings_stats_hint,
                onClick = { onEvent(SettingsEvent.OpenStats) },
            )
            ClickRow(
                Icons.Rounded.RestartAlt,
                R.string.settings_reset_learning,
                R.string.settings_reset_learning_hint,
            ) { onEvent(SettingsEvent.ResetLearning) }
        }

        Group(R.string.settings_group_home, visible = shown == SettingsCategory.Home) {
            DropdownRow(
                R.string.settings_grid,
                GridPreset.entries,
                settings.gridPreset,
                label = { stringResource(it.labelRes()) },
                icon = Icons.Rounded.GridView,
                onSelect = { onEvent(SettingsEvent.SetGrid(it)) },
            )
            ClickRow(Icons.Rounded.Widgets, R.string.settings_edit_home, R.string.settings_edit_home_hint) {
                onEvent(SettingsEvent.EditHome)
            }
            DropdownRow(
                R.string.settings_home_button,
                HomeButtonAction.entries,
                settings.homeButton,
                label = { stringResource(it.labelRes()) },
                icon = Icons.Rounded.RadioButtonChecked,
                onSelect = { value -> onUpdate { it.copy(homeButton = value) } },
            )
        }

        Group(R.string.settings_group_drawer, visible = shown == SettingsCategory.Home) {
            SwitchRow(
                Icons.Rounded.Apps,
                R.string.settings_drawer_transparent,
                R.string.settings_drawer_transparent_hint,
                settings.drawerTransparent,
            ) { value -> onUpdate { it.copy(drawerTransparent = value) } }
            Choice(
                R.string.settings_drawer_layout,
                DrawerLayout.entries,
                settings.drawerLayout,
                label = {
                    stringResource(
                        when (it) {
                            DrawerLayout.List -> R.string.layout_list
                            DrawerLayout.Grid -> R.string.layout_grid
                            DrawerLayout.Pages -> R.string.layout_pages
                        },
                    )
                },
                icon = Icons.Rounded.Apps,
                onSelect = { value -> onUpdate { it.copy(drawerLayout = value) } },
            )
            SwitchRow(
                Icons.Rounded.AutoAwesome,
                R.string.settings_drawer_suggestions,
                R.string.settings_drawer_suggestions_hint,
                settings.drawerSuggestions,
            ) { value -> onUpdate { it.copy(drawerSuggestions = value) } }
            SwitchRow(
                Icons.Rounded.Keyboard,
                R.string.settings_keyboard_on_open,
                R.string.settings_keyboard_on_open_hint,
                settings.keyboardOnOpen,
            ) { value ->
                onUpdate { it.copy(keyboardOnOpen = value) }
            }
            if (settings.drawerLayout != DrawerLayout.List) {
                Choice(
                    R.string.settings_apps_grid,
                    AppsGrid.entries,
                    settings.appsGrid,
                    label = { "${it.columns}×${it.rows}" },
                    icon = Icons.Rounded.GridOn,
                    onSelect = { value -> onUpdate { it.copy(appsGrid = value) } },
                )
            }
        }

        Group(R.string.settings_group_search, visible = shown == SettingsCategory.Search) {
            DropdownRow(
                R.string.settings_auto_open,
                AutoOpen.entries,
                settings.autoOpen,
                label = {
                    stringResource(
                        when (it) {
                            AutoOpen.Off -> R.string.option_off
                            AutoOpen.SingleMatch -> R.string.option_single_match
                            AutoOpen.Learned -> R.string.option_learned
                        },
                    )
                },
                icon = Icons.Rounded.Bolt,
                hint = R.string.settings_auto_open_hint,
                onSelect = { value -> onUpdate { it.copy(autoOpen = value) } },
            )
            SwitchRow(
                Icons.Rounded.Contacts,
                R.string.settings_contacts,
                R.string.settings_contacts_hint,
                settings.contactsInSearch && status.contactsGranted,
            ) { on ->
                if (on) {
                    onEvent(SettingsEvent.RequestContacts)
                } else {
                    onUpdate {
                        it.copy(contactsInSearch = false)
                    }
                }
            }
            SwitchRow(
                Icons.Rounded.Call,
                R.string.settings_call_directly,
                R.string.settings_call_directly_hint,
                settings.directCalls && status.callsGranted,
            ) { enabled ->
                if (enabled) {
                    onEvent(SettingsEvent.RequestCalls)
                } else {
                    onUpdate { it.copy(directCalls = false) }
                }
            }
        }

        // Voice commands live on the round mic beside search; here only how speech is heard.
        Group(R.string.voice_title, visible = shown == SettingsCategory.Search) {
            Text(
                stringResource(R.string.settings_voice_hint),
                Modifier.padding(horizontal = BlinkTheme.tokens.spaceL, vertical = BlinkTheme.tokens.spaceM),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SwitchRow(
                Icons.Rounded.RecordVoiceOver,
                R.string.voice_device_mode,
                R.string.voice_device_mode_hint,
                settings.deviceSpeech,
            ) { on -> onUpdate { it.copy(deviceSpeech = on) } }
            DropdownRow(
                R.string.settings_answer_voice,
                VoiceGender.entries,
                settings.answerVoice,
                label = {
                    stringResource(
                        when (it) {
                            VoiceGender.Female -> R.string.voice_gender_female
                            VoiceGender.Male -> R.string.voice_gender_male
                        },
                    )
                },
                icon = Icons.Rounded.RecordVoiceOver,
                onSelect = { value -> onUpdate { it.copy(answerVoice = value) } },
            )
            ClickRow(Icons.Rounded.SettingsVoice, R.string.voice_speech_settings, R.string.voice_speech_settings_hint) {
                onEvent(SettingsEvent.OpenSpeechSettings)
            }
        }

        Group(R.string.settings_group_look, visible = shown == SettingsCategory.Look) {
            DropdownRow(
                R.string.settings_theme,
                ThemeMode.entries,
                settings.themeMode,
                label = { stringResource(it.labelRes()) },
                icon = Icons.Rounded.Palette,
                onSelect = { mode -> onUpdate { it.copy(themeMode = mode) } },
            )
            Choice(
                R.string.settings_palette,
                Palette.entries,
                settings.palette,
                label = {
                    stringResource(
                        when (it) {
                            Palette.Blink -> R.string.palette_blink
                            Palette.Google -> R.string.palette_google
                            Palette.Wallpaper -> R.string.palette_wallpaper
                        },
                    )
                },
                icon = Icons.Rounded.ColorLens,
                onSelect = { p -> onUpdate { it.copy(palette = p) } },
            )
            DropdownRow(
                R.string.settings_icon_shape,
                IconShape.entries,
                settings.iconShape,
                label = { stringResource(it.labelRes()) },
                icon = Icons.Rounded.Category,
                onSelect = { shape -> onUpdate { it.copy(iconShape = shape) } },
            )
            ClickRow(
                Icons.Rounded.Style,
                R.string.settings_icon_style,
                null,
                value = status.iconPackLabel ?: stringResource(settings.iconStyle.labelRes()),
            ) { onEvent(SettingsEvent.PickIconPack) }
            SwitchRow(
                Icons.Rounded.NotificationsActive,
                R.string.settings_dots,
                R.string.settings_dots_hint,
                settings.notificationDots && status.dotsGranted,
            ) { on ->
                onUpdate { it.copy(notificationDots = on) }
                if (on && !status.dotsGranted) onEvent(SettingsEvent.OpenDotsAccess)
            }
        }

        if (hidden.isNotEmpty()) {
            Group(R.string.settings_hidden_apps, visible = shown == SettingsCategory.Home) {
                hidden.forEach { app ->
                    Row(
                        Modifier.fillMaxWidth().padding(
                            horizontal = BlinkTheme.tokens.spaceL,
                            vertical = BlinkTheme.tokens.spaceS,
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppIcon(app.key, BlinkTheme.tokens.iconS)
                        Spacer(Modifier.width(BlinkTheme.tokens.spaceM))
                        Text(app.label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        IconButton(onClick = { onEvent(SettingsEvent.Unhide(app)) }) {
                            Icon(
                                Icons.Rounded.Visibility,
                                contentDescription = stringResource(R.string.settings_unhide),
                            )
                        }
                    }
                }
            }
        }

        Group(R.string.settings_group_about, visible = shown == SettingsCategory.About) {
            LanguageChoice()
            ClickRow(Icons.Rounded.Info, R.string.settings_privacy_policy, R.string.settings_privacy_policy_hint) {
                legalDocument = "privacy.txt"
            }
            ClickRow(Icons.Rounded.Info, R.string.settings_app_license, R.string.settings_app_license_hint) {
                legalDocument = "app-license.txt"
            }
            ClickRow(Icons.Rounded.Info, R.string.settings_third_party, R.string.settings_third_party_hint) {
                legalDocument = "third-party.txt"
            }
            Text(
                stringResource(R.string.settings_support_contact),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = BlinkTheme.tokens.spaceL, vertical = BlinkTheme.tokens.spaceS),
            )
            ClickRow(Icons.Rounded.Backup, R.string.settings_backup, R.string.settings_backup_hint) {
                onEvent(SettingsEvent.Backup)
            }
            ClickRow(Icons.Rounded.SettingsBackupRestore, R.string.settings_restore, R.string.settings_restore_hint) {
                onEvent(SettingsEvent.Restore)
            }
            ClickRow(
                Icons.Rounded.BugReport,
                R.string.settings_crash_log,
                R.string.settings_crash_log_hint,
                value =
                    status.bugReports
                        .takeIf { it > 0 }
                        ?.let { pluralStringResource(R.plurals.settings_bug_reports_count, it, it) },
            ) {
                onEvent(SettingsEvent.OpenBugReports)
            }
            val version =
                LocalContext.current.let { context ->
                    remember(
                        context,
                    ) { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() }
                }
            Text(
                stringResource(R.string.settings_beta_body, version.orEmpty()),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = BlinkTheme.tokens.spaceL, vertical = BlinkTheme.tokens.spaceS),
            )
            Text(
                stringResource(R.string.settings_about_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = BlinkTheme.tokens.spaceL, vertical = BlinkTheme.tokens.spaceS),
            )
        }
        Spacer(Modifier.height(BlinkTheme.tokens.spaceXl))
    }
}

private fun hasContacts(context: android.content.Context) = hasPermission(context, Manifest.permission.READ_CONTACTS)

private fun hasPermission(
    context: android.content.Context,
    permission: String,
) = androidx.core.content.ContextCompat
    .checkSelfPermission(context, permission) == android.content.pm.PackageManager.PERMISSION_GRANTED

/** Per app: launches the ranker learned from, its arc pin, and a switch to never suggest it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LearnedSheet(
    learned: List<LearnedApp>,
    onNeverSuggest: (App, Boolean) -> Unit,
    onUnpin: (LearnedApp) -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = BlinkTheme.tokens
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Text(
            stringResource(R.string.settings_learned),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = tokens.spaceXl, vertical = tokens.spaceS),
        )
        if (learned.isEmpty()) {
            Text(
                stringResource(R.string.learned_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = tokens.spaceXl, vertical = tokens.spaceL),
            )
        }
        LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = tokens.spaceXl)) {
            items(learned, key = { it.app.key.flatten() }) { entry ->
                val suggest = !entry.neverSuggest
                val suggestLabel = stringResource(R.string.learned_suggest, entry.app.label)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .toggleable(value = suggest, role = Role.Switch) { onNeverSuggest(entry.app, !it) }
                        .padding(horizontal = tokens.spaceXl, vertical = tokens.spaceS),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIcon(entry.app.key, tokens.iconS)
                    Spacer(Modifier.width(tokens.spaceL))
                    Column(Modifier.weight(1f)) {
                        Text(entry.app.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            entry.pinnedSlot?.let { stringResource(R.string.learned_pinned, it + 1) }
                                ?: pluralStringResource(R.plurals.learned_launches, entry.launches, entry.launches),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (entry.pinnedSlot != null) {
                        IconButton(onClick = { onUnpin(entry) }) {
                            Icon(
                                Icons.Rounded.PushPin,
                                contentDescription = stringResource(R.string.learned_unpin, entry.app.label),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    Switch(
                        checked = suggest,
                        onCheckedChange = null,
                        modifier = Modifier.semantics { contentDescription = suggestLabel },
                    )
                }
            }
        }
    }
}

private fun HomeButtonAction.labelRes(): Int =
    when (this) {
        HomeButtonAction.Drawer -> R.string.home_button_drawer
        HomeButtonAction.Search -> R.string.home_button_search
        HomeButtonAction.FirstPage -> R.string.home_button_first_page
        HomeButtonAction.Notifications -> R.string.home_button_notifications
        HomeButtonAction.Nothing -> R.string.home_button_nothing
    }

/**
 * A setting with more choices, or longer names, than fit side by side: one row with the current
 * choice under the title; a tap drops down the full list right under it.
 */
@Composable
private fun <T> DropdownRow(
    title: Int,
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    icon: ImageVector,
    hint: Int? = null,
    onSelect: (T) -> Unit,
) {
    val tokens = BlinkTheme.tokens
    var open by remember { mutableStateOf(false) }
    val arrow by animateFloatAsState(if (open) 180f else 0f, label = "dropdown-arrow")
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.DropdownList) { open = true }
                .padding(horizontal = tokens.spaceL, vertical = tokens.spaceM),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RowIcon(icon)
            Column(Modifier.weight(1f)) {
                Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
                Text(
                    label(selected),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (hint != null) {
                    Text(
                        stringResource(hint),
                        Modifier.padding(top = tokens.spaceXs),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.width(tokens.spaceM))
            Icon(
                Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.rotate(arrow),
            )
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            offset = DpOffset(tokens.spaceXl * 2, 0.dp),
            shape = MaterialTheme.shapes.large,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            options.forEach { option ->
                val chosen = option == selected
                DropdownMenuItem(
                    text = {
                        Text(
                            label(option),
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    onClick = {
                        open = false
                        if (!chosen) onSelect(option)
                    },
                    trailingIcon = {
                        if (chosen) Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    },
                    modifier = Modifier.widthIn(min = 200.dp).semantics { this.selected = chosen },
                )
            }
        }
    }
}

internal fun IconLook.labelRes(): Int =
    when (this) {
        IconLook.Original -> R.string.icon_pack_none
        IconLook.Themed -> R.string.look_themed
        IconLook.Pastel -> R.string.look_pastel
        IconLook.Dark -> R.string.look_dark
        IconLook.Grayscale -> R.string.look_grayscale
    }

/**
 * Every icon style in one place: Blink's built-in styles (any phone), then installed ADW/Nova
 * packs, each previewed on four of your own apps; and a way to find more packs.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IconStyleSheet(
    settings: BlinkSettings,
    packs: List<IconPack>,
    preview: suspend (IconLook, String?, Int) -> List<ImageBitmap>,
    onPick: (IconLook, String?) -> Unit,
    onFindMore: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = BlinkTheme.tokens
    val previewPx = with(LocalDensity.current) { PREVIEW_ICON.roundToPx() }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = tokens.spaceXl)) {
            item {
                Text(
                    stringResource(R.string.settings_icon_style),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = tokens.spaceXl, vertical = tokens.spaceS),
                )
            }
            items(IconLook.entries, key = { "look-${it.name}" }) { look ->
                StyleOption(
                    label = stringResource(look.labelRes()),
                    selected = settings.iconPack == null && settings.iconStyle == look,
                    icons = { preview(look, null, previewPx) },
                    key = look.name,
                ) { onPick(look, null) }
            }
            item {
                Text(
                    stringResource(R.string.icon_style_packs),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = tokens.spaceXl, top = tokens.spaceL, bottom = tokens.spaceXs),
                )
            }
            if (packs.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.icon_pack_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = tokens.spaceXl),
                    )
                }
            }
            items(packs, key = { "pack-${it.packageName}" }) { pack ->
                StyleOption(
                    label = pack.label,
                    selected = settings.iconPack == pack.packageName,
                    icons = { preview(IconLook.Original, pack.packageName, previewPx) },
                    key = pack.packageName,
                ) { onPick(IconLook.Original, pack.packageName) }
            }
            item {
                TextButton(onClick = onFindMore, modifier = Modifier.padding(horizontal = tokens.spaceL)) {
                    Icon(Icons.Rounded.Shop, contentDescription = null)
                    Text(stringResource(R.string.icon_style_find_more), Modifier.padding(start = tokens.spaceS))
                }
            }
        }
    }
}

@Composable
private fun StyleOption(
    label: String,
    selected: Boolean,
    icons: suspend () -> List<ImageBitmap>,
    key: String,
    onClick: () -> Unit,
) {
    val tokens = BlinkTheme.tokens
    val previews by produceState(emptyList<ImageBitmap>(), key) { value = icons() }
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = tokens.spaceL, vertical = tokens.spaceS),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(tokens.spaceM))
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(horizontalArrangement = Arrangement.spacedBy(tokens.spaceXs)) {
            previews.forEach { Image(it, contentDescription = null, modifier = Modifier.size(PREVIEW_ICON)) }
        }
    }
}

private val PREVIEW_ICON = 32.dp

/** A titled group of rows in one rounded card, as in Google's own settings. */
@Composable
private fun Group(
    title: Int,
    visible: Boolean = true,
    content: @Composable () -> Unit,
) {
    if (!visible) return
    val tokens = BlinkTheme.tokens
    Text(
        stringResource(title),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = tokens.spaceXl, top = tokens.spaceXl, bottom = tokens.spaceS),
    )
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = tokens.spaceL),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(vertical = tokens.spaceXs)) { content() }
    }
}

@Composable
private fun RowIcon(icon: ImageVector) {
    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.width(BlinkTheme.tokens.spaceL))
}

@Composable
private fun SwitchRow(
    icon: ImageVector,
    title: Int,
    hint: Int,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = BlinkTheme.tokens.spaceL, vertical = BlinkTheme.tokens.spaceM),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowIcon(icon)
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(BlinkTheme.tokens.spaceM))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun ClickRow(
    icon: ImageVector,
    title: Int,
    hint: Int?,
    value: String? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = BlinkTheme.tokens.spaceL, vertical = BlinkTheme.tokens.spaceM),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowIcon(icon)
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
            val secondary = value ?: hint?.let { stringResource(it) }
            if (secondary != null) {
                Text(
                    secondary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private enum class AppLanguage(
    val tag: String,
) {
    System(""),
    English("en"),
    Hebrew("iw"),
}

/** Per-app language through AppCompat, so it also works on Android 12. */
@Composable
private fun LanguageChoice() {
    val current = AppCompatDelegate.getApplicationLocales().toLanguageTags()
    val selected =
        when {
            current.startsWith("iw") || current.startsWith("he") -> AppLanguage.Hebrew
            current.startsWith("en") -> AppLanguage.English
            else -> AppLanguage.System
        }
    DropdownRow(
        R.string.settings_language,
        AppLanguage.entries,
        selected,
        icon = Icons.Rounded.Language,
        label = {
            when (it) {
                AppLanguage.System -> stringResource(R.string.theme_system)
                AppLanguage.English -> "English"
                AppLanguage.Hebrew -> "עברית"
            }
        },
        onSelect = { lang ->
            AppCompatDelegate.setApplicationLocales(
                if (lang ==
                    AppLanguage.System
                ) {
                    LocaleListCompat.getEmptyLocaleList()
                } else {
                    LocaleListCompat.forLanguageTags(lang.tag)
                },
            )
        },
    )
}

@Composable
fun <T> Choice(
    title: Int,
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    icon: ImageVector? = null,
    onSelect: (T) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = BlinkTheme.tokens.spaceL, vertical = BlinkTheme.tokens.spaceS),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) RowIcon(icon)
            Text(stringResource(title), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = BlinkTheme.tokens.spaceS)) {
            options.forEachIndexed { i, option ->
                SegmentedButton(
                    selected = option == selected,
                    onClick = { onSelect(option) },
                    shape = SegmentedButtonDefaults.itemShape(i, options.size),
                    // The filled segment already shows the choice; the check mark only steals room.
                    icon = {},
                ) { Text(label(option), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}

fun GridPreset.labelRes(): Int =
    when (this) {
        GridPreset.Comfortable -> R.string.grid_comfortable
        GridPreset.Standard -> R.string.grid_standard
        GridPreset.Dense -> R.string.grid_dense
    }

private fun ThemeMode.labelRes(): Int =
    when (this) {
        ThemeMode.System -> R.string.theme_system
        ThemeMode.Light -> R.string.theme_light
        ThemeMode.Dark -> R.string.theme_dark
        ThemeMode.Black -> R.string.theme_black
    }

private fun IconShape.labelRes(): Int =
    when (this) {
        IconShape.Circle -> R.string.shape_circle
        IconShape.Squircle -> R.string.shape_squircle
        IconShape.RoundedSquare -> R.string.shape_rounded
    }

internal enum class SettingsCategory(
    val label: Int,
    val icon: ImageVector,
) {
    Launch(R.string.settings_group_launch, Icons.Rounded.TouchApp),
    Home(R.string.settings_group_home, Icons.Rounded.Home),
    Search(R.string.settings_group_search, Icons.Rounded.Search),
    Look(R.string.settings_group_look, Icons.Rounded.Palette),
    About(R.string.settings_group_about, Icons.Rounded.Info),
}

@Composable
internal fun SettingsLayout(
    category: SettingsCategory,
    onCategory: (SettingsCategory) -> Unit,
    onBack: () -> Unit,
    content: @Composable (SettingsCategory) -> Unit,
) {
    FullScreenPage(R.string.edit_settings, onBack, bottomBar = {
        NavigationBar {
            SettingsCategory.entries.forEach { item ->
                NavigationBarItem(
                    selected = item == category,
                    onClick = { onCategory(item) },
                    icon = { Icon(item.icon, contentDescription = null) },
                    label = { Text(stringResource(item.label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
        }
    }) { padding ->
        // Fade through between tabs; each tab gets its own scroll position.
        AnimatedContent(
            targetState = category,
            transitionSpec = { BlinkMotion.fadeThrough() },
            modifier = Modifier.fillMaxSize(),
            label = "settings-tab",
        ) { shown ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding)) { content(shown) }
        }
    }
}

/**
 * Settings page, edge to edge: a compact bar with the title at the start edge, pinned to the top
 * so the page starts right under the status bar; it tints once content scrolls under it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FullScreenPage(
    title: Int,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    val background = MaterialTheme.colorScheme.surfaceContainerLow
    Scaffold(
        modifier = modifier.fillMaxSize().nestedScroll(scroll.nestedScrollConnection),
        containerColor = background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(title), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.settings_back))
                    }
                },
                actions = actions,
                scrollBehavior = scroll,
                colors =
                    TopAppBarDefaults.topAppBarColors(
                        containerColor = background,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
            )
        },
        bottomBar = bottomBar,
        content = content,
    )
}
