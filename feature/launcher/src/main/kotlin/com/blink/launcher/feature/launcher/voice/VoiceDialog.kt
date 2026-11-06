package com.blink.launcher.feature.launcher.voice

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blink.launcher.feature.launcher.R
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

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Mic, contentDescription = null) },
        title = { Text(stringResource(R.string.voice_title)) },
        text = {
            Column(
                Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(R.string.voice_privacy), style = MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.voice_device_mode))
                        Text(stringResource(R.string.voice_device_mode_hint), style = MaterialTheme.typography.bodySmall)
                    }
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
                    maxLines = 3,
                )
                if (listening || state.busy) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(stringResource(if (listening) R.string.voice_listening else R.string.voice_working))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { if (listening) speech.cancel() else requestListening() },
                        enabled = preferredDeviceSpeech != null && speech.available(useDeviceSpeech) && !state.busy,
                    ) {
                        Text(stringResource(if (listening) R.string.voice_stop else R.string.voice_listen))
                    }
                    TextButton(onClick = {
                        speechError = null
                        vm.run(text)
                    }, enabled = text.isNotBlank() && !listening && !state.busy) {
                        Text(stringResource(R.string.voice_run))
                    }
                }
                speechError?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                if (!useDeviceSpeech && speech.available(true) && speechError in
                    listOf(R.string.voice_model_missing, R.string.voice_unavailable, R.string.voice_speech_failed)
                ) {
                    Button(onClick = {
                        vm.setDeviceSpeech(true)
                        requestListening(deviceSpeech = true)
                    }) { Text(stringResource(R.string.voice_try_device)) }
                }
                state.message?.let { Text(stringResource(it)) }
                if (state.needsContacts) {
                    Text(stringResource(R.string.voice_contacts_needed))
                    Button(onClick = { contactPermission.launch(Manifest.permission.READ_CONTACTS) }) {
                        Text(stringResource(R.string.voice_enable_contacts))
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
                state.choices.forEach { choice ->
                    TextButton(onClick = { vm.choose(choice) }, modifier = Modifier.fillMaxWidth(), enabled = !state.busy) {
                        Column(Modifier.fillMaxWidth()) {
                            Text(choice.title)
                            choice.detail?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                }
                Text(stringResource(R.string.voice_examples), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.voice_close)) } },
    )
}
