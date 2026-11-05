package com.blink.launcher.feature.launcher.settings

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blink.launcher.core.model.GridPreset
import com.blink.launcher.core.model.IconShape
import com.blink.launcher.core.model.ThemeMode
import com.blink.launcher.core.ui.BlinkTheme
import com.blink.launcher.feature.launcher.R
import com.blink.launcher.feature.launcher.common.AppIcon

/** One page, five groups: Launch, Home, Search, Look, About. */
@Composable
fun SettingsScreen(
    vm: SettingsViewModel,
    onBack: () -> Unit,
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
    BackHandler(onBack = onBack)

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState())) {
            Row(Modifier.fillMaxWidth().padding(BlinkTheme.tokens.spaceS), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text(stringResource(R.string.settings_back)) }
                Text(stringResource(R.string.edit_settings), style = MaterialTheme.typography.titleLarge)
            }

            Group(R.string.settings_group_launch)
            SwitchRow(R.string.settings_left_handed, R.string.settings_left_handed_hint, settings.leftHanded) { on ->
                vm.update { it.copy(leftHanded = on) }
            }
            ClickRow(R.string.settings_reset_learning, R.string.settings_reset_learning_hint) { confirmReset = true }

            Group(R.string.settings_group_home)
            Choice(
                R.string.settings_grid,
                GridPreset.entries,
                settings.gridPreset,
                label = { stringResource(it.labelRes()) },
                onSelect = vm::setGrid,
            )

            Group(R.string.settings_group_search)
            SwitchRow(R.string.settings_contacts, R.string.settings_contacts_hint, settings.contactsInSearch && hasContacts(context)) { on ->
                if (on) contactsPermission.launch(Manifest.permission.READ_CONTACTS) else vm.update { it.copy(contactsInSearch = false) }
            }
            ClickRow(R.string.settings_call_directly, R.string.settings_call_directly_hint) {
                callPermission.launch(Manifest.permission.CALL_PHONE)
            }

            Group(R.string.settings_group_look)
            Choice(
                R.string.settings_theme,
                ThemeMode.entries,
                settings.themeMode,
                label = { stringResource(it.labelRes()) },
                onSelect = { mode -> vm.update { it.copy(themeMode = mode) } },
            )
            Choice(
                R.string.settings_icon_shape,
                IconShape.entries,
                settings.iconShape,
                label = { stringResource(it.labelRes()) },
                onSelect = { shape -> vm.update { it.copy(iconShape = shape) } },
            )
            SwitchRow(R.string.settings_themed_icons, R.string.settings_themed_icons_hint, settings.themedIcons) { on ->
                vm.update { it.copy(themedIcons = on) }
            }
            SwitchRow(R.string.settings_dots, R.string.settings_dots_hint, settings.notificationDots && vm.dotsAccessGranted()) { on ->
                vm.update { it.copy(notificationDots = on) }
                if (on && !vm.dotsAccessGranted()) runCatching { context.startActivity(vm.dotsAccessIntent()) }
            }

            if (hidden.isNotEmpty()) {
                Group(R.string.settings_hidden_apps)
                hidden.forEach { app ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = BlinkTheme.tokens.spaceL, vertical = BlinkTheme.tokens.spaceS),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppIcon(app.key, BlinkTheme.tokens.iconS)
                        Spacer(Modifier.width(BlinkTheme.tokens.spaceM))
                        Text(app.label, Modifier.weight(1f))
                        TextButton(onClick = { vm.unhide(app) }) { Text(stringResource(R.string.settings_unhide)) }
                    }
                }
            }

            Group(R.string.settings_group_about)
            Text(
                stringResource(R.string.settings_about_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = BlinkTheme.tokens.spaceL, vertical = BlinkTheme.tokens.spaceS),
            )
        }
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
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text(stringResource(R.string.dialog_cancel)) } },
        )
    }
}

private fun hasContacts(context: android.content.Context) =
    androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED

@Composable
private fun Group(title: Int) {
    HorizontalDivider(Modifier.padding(top = BlinkTheme.tokens.spaceM))
    Text(
        stringResource(title),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = BlinkTheme.tokens.spaceL, top = BlinkTheme.tokens.spaceL, bottom = BlinkTheme.tokens.spaceXs),
    )
}

@Composable
private fun SwitchRow(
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
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun ClickRow(
    title: Int,
    hint: Int,
    onClick: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = BlinkTheme.tokens.spaceL, vertical = BlinkTheme.tokens.spaceM),
    ) {
        Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
        Text(stringResource(hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun <T> Choice(
    title: Int,
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = BlinkTheme.tokens.spaceL, vertical = BlinkTheme.tokens.spaceS)) {
        Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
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

