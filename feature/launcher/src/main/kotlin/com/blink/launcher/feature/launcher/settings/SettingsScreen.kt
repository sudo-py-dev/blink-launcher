package com.blink.launcher.feature.launcher.settings

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.InvertColors
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.ViewWeek
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blink.launcher.core.data.crash.CrashLog
import com.blink.launcher.core.model.GridPreset
import com.blink.launcher.core.model.IconShape
import com.blink.launcher.core.model.Palette
import com.blink.launcher.core.model.ThemeMode
import com.blink.launcher.core.ui.BlinkTheme
import com.blink.launcher.feature.launcher.R
import com.blink.launcher.feature.launcher.common.AppIcon
import kotlinx.coroutines.launch

/** One page, five groups: Launch, Home, Search, Look, About. */
@Composable
fun SettingsScreen(
    vm: SettingsViewModel,
    onBack: () -> Unit,
    onOpenStats: () -> Unit,
) {
    val s by vm.state.collectAsStateWithLifecycle()
    val settings = s ?: return
    val hidden by vm.hiddenApps.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmReset by remember { mutableStateOf(false) }
    val contactsPermission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            vm.update { it.copy(contactsInSearch = granted) }
            vm.onContactsPermissionResult()
        }
    val callPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<Int?>(null) }
    var pickPack by remember { mutableStateOf(false) }
    var usageOn by remember { mutableStateOf(vm.usageAccessGranted()) }
    LifecycleResumeEffect(Unit) {
        usageOn = vm.usageAccessGranted()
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

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState())) {
            Row(
                Modifier.fillMaxWidth().padding(BlinkTheme.tokens.spaceS),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.settings_back),
                    )
                }
                Text(stringResource(R.string.edit_settings), style = MaterialTheme.typography.titleLarge)
            }

            Group(R.string.settings_group_launch) {
                SwitchRow(
                    Icons.Rounded.PanTool,
                    R.string.settings_left_handed,
                    R.string.settings_left_handed_hint,
                    settings.leftHanded,
                ) { on ->
                    vm.update { it.copy(leftHanded = on) }
                }
                SwitchRow(
                    Icons.Rounded.ViewWeek,
                    R.string.settings_prediction_row,
                    R.string.settings_prediction_row_hint,
                    settings.predictionRow,
                ) { on ->
                    vm.update { it.copy(predictionRow = on) }
                }
                ClickRow(
                    Icons.Rounded.QueryStats,
                    R.string.settings_usage,
                    if (usageOn) R.string.settings_usage_on else R.string.settings_usage_off,
                ) {
                    runCatching { context.startActivity(vm.usageAccessIntent()) }
                }
                ClickRow(
                    Icons.Rounded.Insights,
                    R.string.settings_stats,
                    R.string.settings_stats_hint,
                    onClick = onOpenStats,
                )
                ClickRow(
                    Icons.Rounded.RestartAlt,
                    R.string.settings_reset_learning,
                    R.string.settings_reset_learning_hint,
                ) {
                    confirmReset =
                        true
                }
            }

            Group(R.string.settings_group_home) {
                Choice(
                    R.string.settings_grid,
                    GridPreset.entries,
                    settings.gridPreset,
                    label = { stringResource(it.labelRes()) },
                    icon = Icons.Rounded.GridView,
                    onSelect = vm::setGrid,
                )
            }

            Group(R.string.settings_group_search) {
                SwitchRow(
                    Icons.Rounded.Contacts,
                    R.string.settings_contacts,
                    R.string.settings_contacts_hint,
                    settings.contactsInSearch && hasContacts(context),
                ) { on ->
                    if (on) {
                        contactsPermission.launch(Manifest.permission.READ_CONTACTS)
                    } else {
                        vm.update {
                            it.copy(contactsInSearch = false)
                        }
                    }
                }
                ClickRow(Icons.Rounded.Call, R.string.settings_call_directly, R.string.settings_call_directly_hint) {
                    callPermission.launch(Manifest.permission.CALL_PHONE)
                }
            }

            Group(R.string.settings_group_look) {
                Choice(
                    R.string.settings_theme,
                    ThemeMode.entries,
                    settings.themeMode,
                    label = { stringResource(it.labelRes()) },
                    icon = Icons.Rounded.Palette,
                    onSelect = { mode -> vm.update { it.copy(themeMode = mode) } },
                )
                Choice(
                    R.string.settings_palette,
                    Palette.entries,
                    settings.palette,
                    label = { stringResource(if (it == Palette.Google) R.string.palette_google else R.string.palette_wallpaper) },
                    icon = Icons.Rounded.ColorLens,
                    onSelect = { p -> vm.update { it.copy(palette = p) } },
                )
                Choice(
                    R.string.settings_icon_shape,
                    IconShape.entries,
                    settings.iconShape,
                    label = { stringResource(it.labelRes()) },
                    icon = Icons.Rounded.Category,
                    onSelect = { shape -> vm.update { it.copy(iconShape = shape) } },
                )
                ClickRow(
                    Icons.Rounded.Style,
                    R.string.settings_icon_pack,
                    null,
                    value =
                        settings.iconPack?.let { pkg ->
                            vm
                                .installedIconPacks()
                                .firstOrNull {
                                    it.packageName ==
                                        pkg
                                }?.label
                        },
                ) {
                    pickPack = true
                }
                SwitchRow(
                    Icons.Rounded.InvertColors,
                    R.string.settings_themed_icons,
                    R.string.settings_themed_icons_hint,
                    settings.themedIcons,
                ) { on ->
                    vm.update { it.copy(themedIcons = on) }
                }
                SwitchRow(
                    Icons.Rounded.NotificationsActive,
                    R.string.settings_dots,
                    R.string.settings_dots_hint,
                    settings.notificationDots && vm.dotsAccessGranted(),
                ) { on ->
                    vm.update { it.copy(notificationDots = on) }
                    if (on && !vm.dotsAccessGranted()) runCatching { context.startActivity(vm.dotsAccessIntent()) }
                }
            }

            if (hidden.isNotEmpty()) {
                Group(R.string.settings_hidden_apps) {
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
                            Text(app.label, Modifier.weight(1f))
                            IconButton(onClick = { vm.unhide(app) }) {
                                Icon(
                                    Icons.Rounded.Visibility,
                                    contentDescription = stringResource(R.string.settings_unhide),
                                )
                            }
                        }
                    }
                }
            }

            Group(R.string.settings_group_about) {
                LanguageChoice()
                ClickRow(Icons.Rounded.Backup, R.string.settings_backup, R.string.settings_backup_hint) {
                    exportLauncher.launch("blink-layout.json")
                }
                ClickRow(Icons.Rounded.SettingsBackupRestore, R.string.settings_restore, R.string.settings_restore_hint) {
                    importLauncher.launch(arrayOf("application/json"))
                }
                if (CrashLog.entries(context).isNotEmpty()) {
                    ClickRow(Icons.Rounded.BugReport, R.string.settings_crash_log, R.string.settings_crash_log_hint) {
                        CrashLog.shareIntent(context)?.let { runCatching { context.startActivity(it) } }
                    }
                }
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

    message?.let { res ->
        AlertDialog(
            onDismissRequest = { message = null },
            text = { Text(stringResource(res)) },
            confirmButton = { TextButton(onClick = { message = null }) { Text(stringResource(R.string.dialog_ok)) } },
        )
    }
    if (pickPack) {
        val packs = remember { vm.installedIconPacks() }
        AlertDialog(
            onDismissRequest = { pickPack = false },
            title = { Text(stringResource(R.string.settings_icon_pack)) },
            text = {
                Column {
                    PackOption(stringResource(R.string.icon_pack_none), settings.iconPack == null) {
                        vm.update { it.copy(iconPack = null) }
                        pickPack = false
                    }
                    packs.forEach { pack ->
                        PackOption(pack.label, settings.iconPack == pack.packageName) {
                            vm.update { it.copy(iconPack = pack.packageName) }
                            pickPack = false
                        }
                    }
                    if (packs.isEmpty()) {
                        Text(
                            stringResource(R.string.icon_pack_empty),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { pickPack = false },
                ) { Text(stringResource(R.string.dialog_cancel)) }
            },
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

private fun hasContacts(context: android.content.Context) =
    androidx.core.content.ContextCompat
        .checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED

/** A titled group of rows in one rounded card, as in Google's own settings. */
@Composable
private fun Group(
    title: Int,
    content: @Composable () -> Unit,
) {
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
            .clickable { onChange(!checked) }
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
        Switch(checked = checked, onCheckedChange = onChange)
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

@Composable
private fun PackOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = BlinkTheme.tokens.spaceS),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Text(label)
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
    Choice(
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
            Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
        }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = BlinkTheme.tokens.spaceS)) {
            options.forEachIndexed { i, option ->
                SegmentedButton(
                    selected = option == selected,
                    onClick = { onSelect(option) },
                    shape = SegmentedButtonDefaults.itemShape(i, options.size),
                ) { Text(label(option), maxLines = 1) }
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
