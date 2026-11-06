package com.blink.launcher.feature.launcher.voice

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blink.launcher.feature.launcher.R
import com.blink.launcher.feature.launcher.common.AppIcon
import java.util.Locale

@Composable
fun VoiceDialog(
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit,
    vm: VoiceViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val state by vm.state.collectAsStateWithLifecycle()
    val preferredDeviceSpeech by vm.deviceSpeech.collectAsStateWithLifecycle()
    val useDeviceSpeech = preferredDeviceSpeech == true
    var started by remember { mutableStateOf(false) }
    var pendingDeviceSpeech by remember { mutableStateOf(false) }
    var text by rememberSaveable { mutableStateOf("") }
    var language by rememberSaveable {
        mutableStateOf(
            if (configuration.locales[0]
                    .language in listOf("he", "iw")
            ) {
                "he-IL"
            } else {
                "en-US"
            },
        )
    }
    var listening by remember { mutableStateOf(false) }
    var speechError by remember { mutableStateOf<Int?>(null) }
    val speech =
        remember {
            SpeechInput(context, { listening = it }, { heard, final ->
                text = heard
                if (final) vm.run(heard)
            }, { speechError = it })
        }

    fun listen(deviceSpeech: Boolean) {
        speechError = null
        vm.reset()
        speech.start(language, deviceSpeech)
    }
    val microphone =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) listen(pendingDeviceSpeech) else speechError = R.string.voice_mic_denied
        }
    val contactPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), vm::contactsPermission)

    fun requestListening(deviceSpeech: Boolean = useDeviceSpeech) {
        pendingDeviceSpeech = deviceSpeech
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            listen(deviceSpeech)
        } else {
            microphone.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    LaunchedEffect(preferredDeviceSpeech) {
        if (preferredDeviceSpeech != null && !started) {
            started = true
            vm.reset()
            if (speech.available(useDeviceSpeech)) {
                requestListening()
            } else {
                speechError = if (useDeviceSpeech) R.string.voice_device_unavailable else R.string.voice_unavailable
            }
        }
    }
    LaunchedEffect(state.finished, state.launcherSettings) {
        if (state.launcherSettings) {
            onDismiss()
            onOpenSettings()
        } else if (state.finished) {
            onDismiss()
        }
    }
    DisposableEffect(speech) {
        onDispose {
            speech.destroy()
            vm.reset()
        }
    }
    LifecycleResumeEffect(speech) { onPauseOrDispose { speech.cancel() } }

    val canListen = preferredDeviceSpeech != null && speech.available(useDeviceSpeech) && !state.busy
    var optionsOpen by rememberSaveable { mutableStateOf(false) }

    fun run(command: String) {
        speechError = null
        vm.run(command)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Mic, contentDescription = null) },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.voice_title))
                Text(
                    stringResource(R.string.voice_beta),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier =
                        Modifier
                            .background(MaterialTheme.colorScheme.tertiaryContainer, CircleShape)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        },
        text = {
            Column(
                Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // One control: say it (mic) or type it (Go on the keyboard runs it).
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        vm.reset()
                        speechError = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !listening && !state.busy,
                    label = { Text(stringResource(R.string.voice_command_label)) },
                    maxLines = 2,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { if (text.isNotBlank()) run(text) }),
                    trailingIcon = {
                        FilledIconButton(
                            onClick = { if (listening) speech.cancel() else requestListening() },
                            enabled = listening || canListen,
                            modifier = Modifier.padding(end = 4.dp),
                        ) {
                            Icon(
                                if (listening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                contentDescription = stringResource(if (listening) R.string.voice_stop else R.string.voice_listen),
                            )
                        }
                    },
                )
                if (listening || state.busy) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(
                        stringResource(if (listening) R.string.voice_listening else R.string.voice_working),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                speechError?.let {
                    Text(
                        stringResource(it),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                if (!useDeviceSpeech && speech.available(true) && speechError in
                    listOf(R.string.voice_model_missing, R.string.voice_unavailable, R.string.voice_speech_failed)
                ) {
                    FilledTonalButton(onClick = {
                        vm.setDeviceSpeech(true)
                        requestListening(deviceSpeech = true)
                    }) { Text(stringResource(R.string.voice_try_device)) }
                }
                state.message?.let { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium) }
                if (state.needsContacts) {
                    Text(stringResource(R.string.voice_contacts_needed), style = MaterialTheme.typography.bodyMedium)
                    FilledTonalButton(onClick = { contactPermission.launch(Manifest.permission.READ_CONTACTS) }) {
                        Text(stringResource(R.string.voice_enable_contacts))
                    }
                }
                state.confirm?.let { confirm ->
                    Text(confirm.prompt, style = MaterialTheme.typography.bodyLarge)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                        TextButton(onClick = vm::reset, enabled = !state.busy) { Text(stringResource(R.string.voice_no)) }
                        FilledTonalButton(onClick = vm::confirm, enabled = !state.busy) { Text(stringResource(R.string.voice_yes)) }
                    }
                }
                if (state.choices.isNotEmpty()) {
                    Column {
                        state.choices.forEach { choice -> ChoiceRow(choice, enabled = !state.busy) { vm.choose(choice) } }
                    }
                } else if (!listening && !state.busy) {
                    // Examples you can tap: they fill the field and run, and show what to say.
                    val examples =
                        listOf(
                            stringResource(R.string.voice_example_open),
                            stringResource(R.string.voice_example_call),
                            stringResource(R.string.voice_example_message),
                            stringResource(R.string.voice_example_setting),
                            stringResource(R.string.voice_example_blink),
                        )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        examples.forEach { example ->
                            SuggestionChip(
                                onClick = {
                                    text = example
                                    run(example)
                                },
                                label = { Text(example) },
                            )
                        }
                    }
                }
                if (!speech.available(useDeviceSpeech) || speechError == R.string.voice_model_missing ||
                    speechError == R.string.voice_device_language_missing
                ) {
                    TextButton(onClick = {
                        runCatching { context.startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)) }
                            .onFailure { speechError = R.string.voice_action_failed }
                    }) { Text(stringResource(R.string.voice_speech_settings)) }
                }
                // Rarely changed: language and the speech provider, behind one toggle.
                TextButton(onClick = { optionsOpen = !optionsOpen }) {
                    Icon(if (optionsOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null)
                    Text(stringResource(R.string.voice_options), Modifier.padding(start = 8.dp))
                }
                if (optionsOpen) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("en-US", "he-IL").forEach { tag ->
                            FilterChip(
                                selected = language == tag,
                                onClick = {
                                    speech.cancel()
                                    language = tag
                                },
                                label = { Text(Locale.forLanguageTag(tag).getDisplayLanguage(Locale.forLanguageTag(tag))) },
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.voice_device_mode), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                stringResource(R.string.voice_device_mode_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = useDeviceSpeech,
                            enabled = preferredDeviceSpeech != null && !state.busy,
                            onCheckedChange = { enabled ->
                                speech.cancel()
                                speechError = null
                                vm.setDeviceSpeech(enabled)
                            },
                        )
                    }
                    Text(
                        stringResource(R.string.voice_privacy),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { run(text) }, enabled = text.isNotBlank() && !listening && !state.busy) {
                Text(stringResource(R.string.voice_run))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.voice_close)) } },
    )
}

/** One match: what it is (app icon, or a tinted symbol), its name and detail. Tap to do it. */
@Composable
internal fun ChoiceRow(
    choice: VoiceChoice,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val key = choice.appKey
        if (choice.kind == VoiceChoiceKind.App && key != null) {
            AppIcon(key, 40.dp)
        } else {
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    when (choice.kind) {
                        VoiceChoiceKind.Call -> Icons.Rounded.Call
                        VoiceChoiceKind.Message -> Icons.Rounded.Sms
                        else -> Icons.Rounded.Settings
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(choice.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            choice.detail?.let {
                Text(
                    "\u2066$it\u2069",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
