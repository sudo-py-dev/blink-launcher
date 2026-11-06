package com.blink.launcher.feature.launcher.voice

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.blink.launcher.core.data.apps.AppsRepository
import com.blink.launcher.core.data.contacts.ContactsRepository
import com.blink.launcher.core.data.launch.LaunchUseCase
import com.blink.launcher.core.data.settings.SettingsRepository
import com.blink.launcher.core.data.settingslinks.SettingsLinks
import com.blink.launcher.core.model.LaunchSource
import com.blink.launcher.core.prediction.voice.VoiceCommand
import com.blink.launcher.core.prediction.voice.VoiceCommands
import com.blink.launcher.feature.launcher.R
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Choices stay visible until tapped; a voice match never picks an arbitrary person or number. */
data class VoiceChoice(
    val title: String,
    val detail: String? = null,
    val execute: () -> Boolean,
)

data class VoiceUiState(
    val choices: List<VoiceChoice> = emptyList(),
    val message: Int? = null,
    val busy: Boolean = false,
    val needsContacts: Boolean = false,
    val finished: Boolean = false,
    val launcherSettings: Boolean = false,
)

@HiltViewModel
class VoiceViewModel
    @Inject
    constructor(
        private val apps: AppsRepository,
        private val contacts: ContactsRepository,
        private val launcher: LaunchUseCase,
        private val settingsLinks: SettingsLinks,
        private val settings: SettingsRepository,
        @ApplicationContext private val context: Context,
    ) : ViewModel() {
        private val _state = MutableStateFlow(VoiceUiState())
        val state = _state.asStateFlow()
        val deviceSpeech: StateFlow<Boolean?> =
            settings.settings
                .map { it.deviceSpeech }
                .stateIn(viewModelScope, SharingStarted.Eagerly, null)

        fun setDeviceSpeech(enabled: Boolean) {
            viewModelScope.launch { settings.update { it.copy(deviceSpeech = enabled) } }
        }

        private var job: Job? = null
        private var pending = ""

        fun reset() {
            job?.cancel()
            pending = ""
            _state.value = VoiceUiState()
        }

        fun run(raw: String) {
            job?.cancel()
            pending = raw
            _state.value = VoiceUiState(busy = true)
            job =
                viewModelScope.launch {
                    when (val command = VoiceCommands.parse(raw)) {
                        is VoiceCommand.Open -> {
                            open(command.name)
                        }

                        is VoiceCommand.Setting -> {
                            setting(command.name)
                        }

                        is VoiceCommand.Call -> {
                            person(command.name, call = true)
                        }

                        is VoiceCommand.Message -> {
                            person(command.name, call = false)
                        }

                        is VoiceCommand.Search -> {
                            finish(launcher.searchWeb(command.query))
                        }

                        VoiceCommand.DeviceSettings -> {
                            finish(
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                }.isSuccess,
                            )
                        }

                        VoiceCommand.LauncherSettings -> {
                            _state.value = VoiceUiState(launcherSettings = true)
                        }

                        VoiceCommand.Home -> {
                            _state.value = VoiceUiState(finished = true)
                        }

                        VoiceCommand.Help -> {
                            _state.value = VoiceUiState()
                        }

                        VoiceCommand.Unknown -> {
                            _state.value = VoiceUiState(message = R.string.voice_unknown)
                        }
                    }
                }
        }

        fun choose(choice: VoiceChoice) {
            // Disable old choices immediately so repeated taps cannot start duplicate calls.
            if (choice !in _state.value.choices || _state.value.busy) return
            _state.value = VoiceUiState(busy = true)
            finish(choice.execute())
        }

        fun contactsPermission(granted: Boolean) {
            contacts.onPermissionChanged()
            if (!granted) {
                _state.value = VoiceUiState(message = R.string.voice_contacts_denied)
                return
            }
            job =
                viewModelScope.launch {
                    settings.update { it.copy(contactsInSearch = true) }
                    run(pending)
                }
        }

        private fun open(name: String) {
            // Known settings aliases such as "Wi-Fi" are useful without the extra word "settings".
            val links = settingMatches(name)
            val matches = VoiceCommands.matches(name, apps.apps.value) { it.label }
            if (matches.isEmpty() && links.isNotEmpty()) {
                setting(name)
                return
            }
            val choices =
                matches.map { app ->
                    VoiceChoice(app.label, app.key.packageName) { launcher.launch(app.key, LaunchSource.Voice) }
                }
            if (choices.size == 1) finish(choices.single().execute()) else choices(choices)
        }

        private fun settingMatches(name: String) =
            settingsLinks.all.filter { link ->
                (listOf(link.label, link.id.replace('_', ' ')) + link.keywords).any { VoiceCommands.key(it) == VoiceCommands.key(name) }
            }

        private fun setting(name: String) {
            val options = settingMatches(name).map { link -> VoiceChoice(link.label) { settingsLinks.open(link) } }
            if (options.size == 1) finish(options.single().execute()) else choices(options)
        }

        private suspend fun person(
            name: String,
            call: Boolean,
        ) {
            val digits = name.filter(Char::isDigit)
            if (digits.length >= 3 && name.all { it.isDigit() || it in "+-() " }) {
                choices(
                    listOf(
                        VoiceChoice(
                            if (call) context.getString(R.string.voice_call_number) else context.getString(R.string.voice_message_number),
                            name,
                        ) {
                            if (call) contacts.call(name) else contacts.message(name)
                        },
                    ),
                )
                return
            }
            if (!contacts.hasPermission() || !settings.settings.first().contactsInSearch) {
                _state.value = VoiceUiState(needsContacts = true)
                return
            }
            val found = contacts.search(name, limit = 20)
            val matches = VoiceCommands.matches(name, found) { it.name }.ifEmpty { found }
            val options =
                matches.flatMap { contact ->
                    contact.phones.distinct().map { number ->
                        VoiceChoice(contact.name, number) { if (call) contacts.call(number) else contacts.message(number) }
                    }
                }
            choices(options, if (call) R.string.voice_confirm_call else R.string.voice_confirm_message)
        }

        private fun choices(
            options: List<VoiceChoice>,
            message: Int = R.string.voice_choose,
        ) {
            _state.value = VoiceUiState(choices = options, message = if (options.isEmpty()) R.string.voice_no_match else message)
        }

        private fun finish(success: Boolean) {
            _state.value = if (success) VoiceUiState(finished = true) else VoiceUiState(message = R.string.voice_action_failed)
        }
    }
