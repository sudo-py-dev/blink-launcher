package com.blink.launcher.feature.launcher.voice

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.blink.launcher.core.data.apps.AppsRepository
import com.blink.launcher.core.data.contacts.ContactsRepository
import com.blink.launcher.core.data.launch.LaunchLogRepository
import com.blink.launcher.core.data.launch.LaunchUseCase
import com.blink.launcher.core.data.settings.SettingsRepository
import com.blink.launcher.core.data.settingslinks.SettingsLink
import com.blink.launcher.core.data.settingslinks.SettingsLinks
import com.blink.launcher.core.data.shortcuts.ShortcutsRepository
import com.blink.launcher.core.model.App
import com.blink.launcher.core.model.AppKey
import com.blink.launcher.core.model.AppShortcut
import com.blink.launcher.core.model.ContactAction
import com.blink.launcher.core.model.LaunchSource
import com.blink.launcher.core.model.Messenger
import com.blink.launcher.core.model.VoiceGender
import com.blink.launcher.core.prediction.search.AppVocabulary
import com.blink.launcher.core.prediction.search.SearchItem
import com.blink.launcher.core.prediction.search.SearchLearning
import com.blink.launcher.core.prediction.search.SearchMatcher
import com.blink.launcher.core.prediction.search.TextNormalizer
import com.blink.launcher.core.prediction.search.TinyTextModel
import com.blink.launcher.core.prediction.voice.SmallTalk
import com.blink.launcher.core.prediction.voice.VoiceActivity
import com.blink.launcher.core.prediction.voice.VoiceAnswer
import com.blink.launcher.core.prediction.voice.VoiceAnswers
import com.blink.launcher.core.prediction.voice.VoiceCommand
import com.blink.launcher.core.prediction.voice.VoiceCommands
import com.blink.launcher.core.prediction.voice.VoiceTopic
import com.blink.launcher.feature.launcher.R
import com.blink.launcher.feature.launcher.voice.nlu.CommandInterpreter
import com.blink.launcher.feature.launcher.voice.nlu.CommandSource
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject

enum class VoiceChoiceKind { App, Setting, Call, Message }

/** Choices stay visible until tapped; a voice match never picks an arbitrary person or number. */
data class VoiceChoice(
    val title: String,
    val detail: String? = null,
    val kind: VoiceChoiceKind = VoiceChoiceKind.App,
    /** The app's icon for [VoiceChoiceKind.App] rows. */
    val appKey: AppKey? = null,
    val execute: () -> Boolean,
)

/** One action found and waiting for a yes: [prompt] is asked aloud and shown. */
data class VoiceConfirm(
    val prompt: String,
    val execute: () -> Boolean,
)

data class VoiceUiState(
    val choices: List<VoiceChoice> = emptyList(),
    val confirm: VoiceConfirm? = null,
    val message: Int? = null,
    /** A spoken answer to a question ("It's 8:15 PM"), shown and said aloud. */
    val answer: String? = null,
    /** After saying [answer], listen for a request ("Hi! What can I do for you?"). */
    val listenAfter: Boolean = false,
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
        private val launchLog: LaunchLogRepository,
        private val settingsLinks: SettingsLinks,
        private val shortcuts: ShortcutsRepository,
        private val activities: VoiceActivityRunner,
        private val settings: SettingsRepository,
        private val interpreter: CommandInterpreter,
        private val questions: VoiceQuestionAnswers,
        private val media: VoiceMediaActions,
        @ApplicationContext private val context: Context,
    ) : ViewModel() {
        private val _state = MutableStateFlow(VoiceUiState())
        val state = _state.asStateFlow()
        val deviceSpeech: StateFlow<Boolean?> =
            settings.settings
                .map { it.deviceSpeech }
                .stateIn(viewModelScope, SharingStarted.Eagerly, null)
        val answerVoice: StateFlow<VoiceGender> =
            settings.settings
                .map { it.answerVoice }
                .stateIn(viewModelScope, SharingStarted.Eagerly, VoiceGender.Female)

        private var job: Job? = null
        private var pending = ""
        private val modelMutex = Mutex()
        private var modelApps: List<App> = emptyList()
        private var textModel = TinyTextModel<App>(emptyList())

        private suspend fun suggestions(
            name: String,
            list: List<App>,
        ): List<App> =
            withContext(Dispatchers.Default) {
                val model =
                    modelMutex.withLock {
                        if (modelApps != list) {
                            textModel =
                                TinyTextModel(
                                    list.flatMap { app ->
                                        (listOf(app.label) + AppVocabulary.aliases(app.key.packageName)).map { app to it }
                                    },
                                )
                            modelApps = list.toList()
                        }
                        textModel
                    }
                val indexed =
                    list.flatMap { app ->
                        (listOf(app.label) + AppVocabulary.aliases(app.key.packageName)).map {
                            SearchItem(app, app.key.flatten(), it)
                        }
                    }
                (SearchMatcher(indexed).search(name) + model.suggest(name)).distinct().take(MAX_FUZZY)
            }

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
                    val interpretation = interpreter.interpret(raw)
                    if (interpretation.source == CommandSource.Rejected) {
                        // The model heard "don't", "cancel that", two actions, or similar: do nothing.
                        _state.value = VoiceUiState(message = R.string.voice_unknown)
                        return@launch
                    }
                    dispatch(interpretation.command)
                }
        }

        /** Carries out one understood command (also used for spoken corrections). */
        private suspend fun dispatch(command: VoiceCommand) {
            when (command) {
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
                    person(command.name, call = false, messenger = command.messenger)
                }

                is VoiceCommand.Activity -> {
                    activity(command.activity)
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
                    _state.value = VoiceUiState(answer = context.getString(R.string.voice_reply_help), listenAfter = true)
                }

                is VoiceCommand.Chat -> {
                    _state.value = chat(command.kind)
                }

                is VoiceCommand.Play -> {
                    finish(media.play(command.query, command.app))
                }

                is VoiceCommand.Weather -> {
                    finish(media.weather(command.place))
                }

                // A misheard place must not start a drive: asked aloud first.
                is VoiceCommand.Navigate -> {
                    val app = media.navigationApp(command.app)
                    ask(
                        if (app != null) {
                            context.getString(R.string.voice_confirm_navigate, command.destination, media.label(app))
                        } else {
                            context.getString(R.string.voice_confirm_navigate_plain, command.destination)
                        },
                    ) { media.navigate(command.destination, app) }
                }

                is VoiceCommand.Nearby -> {
                    finish(media.nearby(command.place))
                }

                is VoiceCommand.Volume -> {
                    finish(media.volume(command.change))
                }

                is VoiceCommand.Question -> {
                    _state.value = VoiceUiState(answer = questions.answer(command.question))
                }

                VoiceCommand.Unknown -> {
                    _state.value = VoiceUiState(message = R.string.voice_unknown)
                }
            }
        }

        /** Small talk: a short reply; a greeting or "how are you" then listens for a request. */
        private fun chat(kind: SmallTalk): VoiceUiState {
            val hour =
                java.time.LocalTime
                    .now()
                    .hour
            return when (kind) {
                SmallTalk.Greeting -> {
                    val reply =
                        when (hour) {
                            in MORNING -> R.string.voice_reply_greeting_morning
                            in EVENING -> R.string.voice_reply_greeting_evening
                            else -> R.string.voice_reply_greeting
                        }
                    VoiceUiState(answer = context.getString(reply), listenAfter = true)
                }

                SmallTalk.HowAreYou -> {
                    VoiceUiState(answer = context.getString(R.string.voice_reply_how_are_you), listenAfter = true)
                }

                SmallTalk.Thanks -> {
                    VoiceUiState(answer = context.getString(R.string.voice_reply_thanks))
                }

                SmallTalk.Name -> {
                    VoiceUiState(answer = context.getString(R.string.voice_reply_name))
                }
            }
        }

        private fun activity(activity: VoiceActivity) {
            if (activity is VoiceActivity.Flashlight && !activities.hasTorch()) {
                _state.value = VoiceUiState(message = R.string.voice_flash_unavailable)
            } else {
                val topic =
                    when (activity) {
                        is VoiceActivity.Alarm -> VoiceTopic.Alarm
                        is VoiceActivity.Timer -> VoiceTopic.Timer
                        else -> VoiceTopic.Other
                    }
                ask(activities.prompt(activity), topic) { activities.run(activity) }
            }
        }

        /**
         * A spoken answer to the pending question. "כן" does it; "כן ואז תפתח וואטסאפ" does it and
         * runs the rest; "לא" cancels; "לא, תכבה את הפנס" cancels and runs the rest; "לא, בשמונה"
         * or "לא, לאבא" corrects just the time or person; a whole new command replaces the question.
         */
        fun answer(text: String) {
            if (_state.value.confirm == null || _state.value.busy) return
            val (answer, rest) = VoiceAnswers.split(text)
            if (answer == VoiceAnswer.Yes) {
                confirm(next = rest)
                return
            }
            if (rest.isEmpty()) {
                // "No" closes; an unclear sound keeps the question and its buttons.
                if (answer == VoiceAnswer.No) _state.value = VoiceUiState(finished = true)
                return
            }
            job?.cancel()
            val currentTopic = topic
            val previous = _state.value
            pending = rest
            _state.value = VoiceUiState(busy = true)
            job =
                viewModelScope.launch {
                    val interpretation = interpreter.interpret(rest)
                    if (interpretation.source == CommandSource.Model) {
                        dispatch(interpretation.command)
                        return@launch
                    }
                    if (interpretation.analysis == null || interpretation.analysis.intent != "unknown" ||
                        CommandInterpreter.leadsWithNegation(rest) || CommandInterpreter.cancelsItself(rest) ||
                        interpretation.analysis.risks.any { (risk, value) ->
                            risk in setOf("negation", "cancellation", "multi_action") && value >= .5
                        }
                    ) {
                        _state.value = VoiceUiState(message = R.string.voice_unknown)
                        return@launch
                    }
                    val correction = VoiceAnswers.correction(currentTopic, rest)
                    if (answer == VoiceAnswer.Unclear && correction == null && rest.split(' ').size < 2) {
                        _state.value = previous
                    } else {
                        dispatch(correction ?: VoiceCommand.Unknown)
                    }
                }
        }

        /** "Yes" to the question asked aloud; [next] is a command said after the yes. */
        fun confirm(next: String = "") {
            val confirm = _state.value.confirm ?: return
            if (_state.value.busy) return
            _state.value = VoiceUiState(busy = true)
            val done = confirm.execute()
            if (done && next.isNotBlank()) run(next) else finish(done)
        }

        /** What the pending question is about, so "לא, בשמונה" can change just the time. */
        private var topic: VoiceTopic = VoiceTopic.Other

        private fun ask(
            prompt: String,
            topic: VoiceTopic = VoiceTopic.Other,
            execute: () -> Boolean,
        ) {
            this.topic = topic
            _state.value = VoiceUiState(confirm = VoiceConfirm(prompt, execute))
        }

        /**
         * App shortcuts whose label was said ("new chat", "סריקת מסמך"); the app's name said too
         * ranks its shortcuts first. One clear winner is asked about; several are listed.
         */
        private fun shortcut(raw: String): Boolean {
            val said = " " + TextNormalizer.spellingKey(VoiceCommands.stripFillers(raw)) + " "
            if (said.isBlank()) return false
            val byKey = apps.apps.value.associateBy { it.key }
            val ranked =
                shortcuts.all.value
                    .mapNotNull { s ->
                        val labels =
                            listOfNotNull(s.shortLabel, s.longLabel)
                                .map(TextNormalizer::spellingKey)
                                .filter { it.length >= MIN_SHORTCUT_LABEL }
                        val hit = labels.filter { said.contains(" $it ") }.maxOfOrNull { it.length } ?: return@mapNotNull null
                        val app = s.appKey?.let(byKey::get)
                        val appSaid = app != null && said.contains(" " + TextNormalizer.spellingKey(app.label) + " ")
                        Triple(s, app, hit + if (appSaid) APP_NAMED_BONUS else 0)
                    }.sortedByDescending { it.third }
            if (ranked.isEmpty()) return false
            val best = ranked.first()
            val clear = ranked.size == 1 || ranked[1].third < best.third
            if (clear) {
                val (s, app, _) = best
                ask(
                    if (app != null) {
                        context.getString(R.string.voice_confirm_shortcut, s.shortLabel, app.label)
                    } else {
                        context.getString(R.string.voice_confirm_shortcut_plain, s.shortLabel)
                    },
                ) { launcher.launchShortcut(s.key, LaunchSource.Voice) }
            } else {
                choices(ranked.take(MAX_FUZZY).map { (s, app, _) -> shortcutChoice(s, app) })
            }
            return true
        }

        private fun shortcutChoice(
            s: AppShortcut,
            app: App?,
        ) = VoiceChoice(s.shortLabel, app?.label, VoiceChoiceKind.App, s.appKey) { launcher.launchShortcut(s.key, LaunchSource.Voice) }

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

        private suspend fun open(name: String) {
            // Known settings aliases such as "Wi-Fi" are useful without the extra word "settings".
            val links = settingMatches(name)
            val list = apps.apps.value
            // Everything said is exactly one app's name ("Play Store"): open it, however the model
            // split the words (it may keep only "store" as the name).
            VoiceCommands.exact(VoiceCommands.stripFillers(pending), list) { it.label }.singleOrNull()?.let {
                finish(launcher.launch(it.key, LaunchSource.Voice))
                return
            }
            // An app picked from the list after these same words before opens at once.
            learned(name, list)?.let {
                finish(launcher.launch(it.key, LaunchSource.Voice))
                return
            }
            val matches = VoiceCommands.matches(name, list) { it.label }
            // Said in Hebrew ("נטפליקס") or by a known alias ("הודעות" is the SMS app): one such app
            // opens at once, and an app wins over a settings page that shares the word.
            val sure = matches.ifEmpty { soundsLike(name, list) }
            if (sure.size == 1) {
                finish(launcher.launch(sure.single().key, LaunchSource.Voice))
                return
            }
            if (sure.isNotEmpty()) {
                choices(sure.map { appChoice(it, name) })
                return
            }
            if (links.isNotEmpty()) {
                setting(name)
                return
            }
            // No app by that name: maybe a shortcut ("open new chat in WhatsApp").
            if (matches.isEmpty() && shortcut(pending)) return
            // Nothing by name: the search matcher's phonetic and typo tiers catch speech such as
            // "וואטסאפ" for WhatsApp. Fuzzy hits are only offered, never opened by themselves.
            val candidates =
                matches.ifEmpty {
                    suggestions(name, list)
                }
            choices(candidates.map { appChoice(it, name) })
        }

        /**
         * A tap on the list: opens [app] and remembers that [said] meant it, so the same words open
         * it at once next time. Only manual choices are remembered, never automatic opens.
         */
        private fun openChosen(
            app: App,
            said: String,
        ): Boolean = launcher.launch(app.key, LaunchSource.Voice, normalizedQuery = SearchLearning.voiceKey(said))

        /** The app chosen for exactly these words before, if one clearly leads. */
        private suspend fun learned(
            said: String,
            list: List<App>,
        ): App? {
            val picks = launchLog.learnedChoices().first()[SearchLearning.voiceKey(said)] ?: return null
            val byId = list.associateBy { it.key.flatten() }
            val id = SearchLearning.preferred(picks, byId.keys, minimum = 1) ?: return null
            return byId[id]
        }

        /**
         * Apps whose whole name or alias is what was said, in another script or spelling; only the
         * best tier is kept, so an exact sound ("ויבר" → Viber) beats a folded one (Uber).
         */
        private fun soundsLike(
            name: String,
            list: List<App>,
        ): List<App> {
            val scored =
                list.associateWith { app ->
                    val alias = VoiceCommands.exact(name, AppVocabulary.aliases(app.key.packageName)) { it }.isNotEmpty()
                    if (alias) VoiceCommands.SOUND_EXACT else VoiceCommands.soundMatch(name, app.label)
                }
            val best = scored.values.maxOrNull()?.takeIf { it > 0 } ?: return emptyList()
            return scored.filterValues { it == best }.keys.toList()
        }

        private fun appChoice(
            app: App,
            said: String,
        ) = VoiceChoice(app.label, kind = VoiceChoiceKind.App, appKey = app.key) { openChosen(app, said) }

        /** Spaces ignored: speech gives "wifi", "wi fi" or "Wi-Fi" for the same thing. */
        private fun settingMatches(name: String): List<SettingsLink> {
            val wanted = VoiceCommands.key(name).replace(" ", "")
            if (wanted.isEmpty()) return emptyList()
            val spelled = VoiceCommands.spellingKey(name)
            return settingsLinks.all.filter { link ->
                (listOf(link.label, link.id.replace('_', ' ')) + link.keywords).any {
                    VoiceCommands.key(it).replace(" ", "") == wanted || VoiceCommands.spellingKey(it) == spelled
                }
            }
        }

        private fun setting(name: String) {
            val options =
                settingMatches(name).map { link ->
                    VoiceChoice(link.label, kind = VoiceChoiceKind.Setting) { settingsLinks.open(link) }
                }
            if (options.size == 1) finish(options.single().execute()) else choices(options)
        }

        private suspend fun person(
            name: String,
            call: Boolean,
            messenger: Messenger? = null,
        ) {
            val digits = name.filter(Char::isDigit)
            if (messenger == null && digits.length >= 3 && name.all { it.isDigit() || it in "+-() " }) {
                // The isolate keeps "+972 50…" in order inside a Hebrew sentence.
                ask(
                    context.getString(if (call) R.string.voice_ask_call else R.string.voice_ask_message, "\u2066$name\u2069"),
                    VoiceTopic.Person(call, messenger),
                ) {
                    if (call) contacts.call(name) else contacts.message(name)
                }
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
                    if (messenger != null) {
                        contact.messengers.filter { it.messenger == messenger }.map { handle ->
                            VoiceChoice(contact.name, messenger.name, VoiceChoiceKind.Message) {
                                val done = contacts.openMessenger(handle)
                                if (done) {
                                    contacts.remember(contact, ContactAction.Messenger)
                                    launcher.logContact(contact.lookupKey, ContactAction.Messenger, LaunchSource.Voice)
                                }
                                done
                            }
                        }
                    } else {
                        contact.phones.distinct().map { number ->
                            VoiceChoice(contact.name, number, if (call) VoiceChoiceKind.Call else VoiceChoiceKind.Message) {
                                val done = if (call) contacts.call(number) else contacts.message(number)
                                // Learned like a launch, so a person you call often can become a suggestion.
                                if (done) {
                                    launcher.logContact(
                                        contact.lookupKey,
                                        if (call) ContactAction.Call else ContactAction.Message,
                                        LaunchSource.Voice,
                                    )
                                }
                                done
                            }
                        }
                    }
                }
            val only = options.singleOrNull()
            if (only != null) {
                // One person, one number: ask aloud, so a hands-free "yes" is enough.
                ask(
                    context.getString(if (call) R.string.voice_ask_call else R.string.voice_ask_message, only.title),
                    VoiceTopic.Person(call, messenger),
                    only.execute,
                )
                return
            }
            choices(options, if (call) R.string.voice_confirm_call else R.string.voice_confirm_message)
        }

        private fun choices(
            options: List<VoiceChoice>,
            message: Int = R.string.voice_choose,
        ) {
            _state.value = VoiceUiState(choices = options, message = if (options.isEmpty()) R.string.voice_no_match else message)
        }

        private companion object {
            val MORNING = 5..11
            val EVENING = 17..23
            const val MAX_FUZZY = 4
            const val MIN_SHORTCUT_LABEL = 3
            const val APP_NAMED_BONUS = 100
        }

        private fun finish(success: Boolean) {
            _state.value = if (success) VoiceUiState(finished = true) else VoiceUiState(message = R.string.voice_action_failed)
        }
    }
