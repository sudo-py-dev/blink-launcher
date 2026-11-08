package com.blink.launcher.feature.launcher.voice.nlu

import android.content.Context
import android.util.Log
import com.blink.launcher.core.prediction.voice.VoiceActivities
import com.blink.launcher.core.prediction.voice.VoiceActivity
import com.blink.launcher.core.prediction.voice.VoiceCommand
import com.blink.launcher.core.prediction.voice.VoiceCommands
import com.blink.launcher.core.prediction.voice.VoiceMediaCommands
import com.blink.launcher.core.prediction.voice.VoiceQuestion
import com.blink.launcher.core.prediction.voice.VolumeChange
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Who decided a command. [Rejected]: the model flagged negation, cancellation or similar. */
enum class CommandSource { Model, Parser, Rejected }

data class Interpretation(
    val command: VoiceCommand,
    val source: CommandSource,
    val analysis: ModelAnalysis? = null,
)

/**
 * Beta: the on-device model decides first; the fixed-grammar parser covers what the model
 * does not accept. Downstream, people are still chosen by a tap, never called directly.
 */
@Singleton
class CommandInterpreter
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        private val mutex = Mutex()
        private var model: CommandModel? = null
        private var loadFailed = false

        suspend fun interpret(text: String): Interpretation =
            withContext(Dispatchers.Default) {
                val analysis =
                    mutex.withLock {
                        val engine = load()
                        engine?.let {
                            runCatching { it.analyze(text) }
                                .onFailure { e ->
                                    Log.w(TAG, "Model inference failed", e)
                                }.getOrNull()
                        }
                    }
                decide(text, analysis, model?.policy)
            }

        private fun load(): CommandModel? {
            if (model == null && !loadFailed) {
                model =
                    runCatching { CommandModel(context.assets) }
                        .onFailure {
                            loadFailed = true
                            Log.w(TAG, "Command model unavailable; using the parser", it)
                        }.getOrNull()
            }
            return model
        }

        companion object {
            private const val TAG = "CommandInterpreter"

            /** Pure decision rule, shared with tests and the debug diagnostics. */
            fun decide(
                text: String,
                analysis: ModelAnalysis?,
                policy: CommandPolicy?,
            ): Interpretation {
                // "אל תתקשר לאמא" / "don't call mom": never act, whatever the model says.
                // "…, שכח מזה" / "…, never mind": the request takes itself back.
                if (leadsWithNegation(text) || cancelsItself(text)) {
                    return Interpretation(VoiceCommand.Unknown, CommandSource.Rejected, analysis)
                }
                if (analysis != null && analysis.accepted) {
                    toCommand(analysis, text)?.let { return Interpretation(it, CommandSource.Model, analysis) }
                }
                // Not accepted by the model: fixed activity words ("סלפי", "טיימר 5 דקות"), then the grammar.
                val parsed = VoiceActivities.match(text)?.let(VoiceCommand::Activity) ?: VoiceCommands.parse(text)
                val vetoes =
                    analysis != null && policy != null && policy.riskVeto &&
                        analysis.risks
                            .filterKeys { it in policy.vetoRisks }
                            .values
                            .any { it >= policy.riskLimit }
                // Closing the dialog or showing help is harmless, so only actions are vetoed.
                if (vetoes && parsed !is VoiceCommand.Home && parsed !is VoiceCommand.Help) {
                    return Interpretation(VoiceCommand.Unknown, CommandSource.Rejected, analysis)
                }
                if (policy != null && !policy.parserFallback && analysis != null) {
                    return Interpretation(VoiceCommand.Unknown, CommandSource.Rejected, analysis)
                }
                return Interpretation(parsed, CommandSource.Parser, analysis)
            }

            private val negations =
                listOf(
                    "אל",
                    "לא",
                    "אסור",
                    "בשום אופן",
                    "אין צורך",
                    "אני לא רוצה",
                    "don't",
                    "dont",
                    "do not",
                    "never",
                    "no need to",
                    "there's no need to",
                    "i don't want",
                    "i do not want",
                    "не",
                    "ne",
                    "jamais",
                    "surtout pas",
                    "pas besoin",
                ).map(VoiceCommands::key)

            /** Spoken endings that withdraw the request just made. */
            private val cancellations =
                listOf(
                    "never mind",
                    "nevermind",
                    "no wait",
                    "actually cancel",
                    "forget it",
                    "forget that",
                    "scratch that",
                    "cancel that",
                    "actually no",
                    "no stop",
                    "לא משנה",
                    "רגע לא",
                    "בעצם לא",
                    "עזוב",
                    "עזוב את זה",
                    "תבטל",
                    "בעצם תבטל",
                    "שכח מזה",
                    "תשכח מזה",
                    "תשכחי מזה",
                    "отмена",
                    "не надо",
                    "отмени",
                    "передумал",
                    "annule",
                    "non laisse",
                    "en fait non",
                    "oublie ça",
                    "non stop",
                ).map(VoiceCommands::key)
            private val chineseCancellations = listOf("算了", "不要了", "取消吧", "不用", "还是算了")

            /** The request ends by taking itself back; a cancellation said alone is not a request at all. */
            fun cancelsItself(text: String): Boolean {
                val stripped = VoiceCommands.stripFillers(text).trim()
                if (chineseCancellations.any { stripped.endsWith(it) && stripped.length > it.length + 1 }) return true
                val words = VoiceCommands.key(stripped)
                return cancellations.any { words.endsWith(" $it") }
            }

            private val chineseNegations = listOf("不要", "别", "请不要", "千万别", "不用")

            /** The request starts by negating itself (after wake words and "please"). */
            fun leadsWithNegation(text: String): Boolean {
                val stripped = VoiceCommands.stripFillers(text).trim()
                if (chineseNegations.any { stripped.startsWith(it) }) return true
                val words = VoiceCommands.key(stripped)
                return negations.any { words == it || words.startsWith("$it ") }
            }

            private val messengerJoiners = setOf("on", "via", "using", "in", "with", "דרך", "ב", "באמצעות")

            /**
             * The model sometimes keeps the app inside the name ("אבא בוואטסאפ"): a trailing
             * messenger name, with or without a glued ב, is split off as the messenger.
             */
            fun splitMessenger(name: String): VoiceCommand.Message {
                val words = name.trim().split(Regex("\\s+"))
                for (take in 2 downTo 1) {
                    if (words.size <= take) continue
                    val tail = words.takeLast(take).joinToString(" ")
                    val messenger =
                        listOf(tail, tail.removePrefix("ב"), tail.removePrefix("ל")).firstNotNullOfOrNull(VoiceCommands::messenger)
                            ?: continue
                    var person = words.dropLast(take)
                    if (person.size > 1 && person.last().lowercase() in messengerJoiners) person = person.dropLast(1)
                    return VoiceCommand.Message(person.joinToString(" "), messenger)
                }
                return VoiceCommand.Message(name)
            }

            private val anyMusic =
                listOf("music", "some music", "songs", "a song", "something", "מוזיקה", "שירים", "שיר", "משהו", "קצת מוזיקה")
                    .map(VoiceCommands::key)
                    .toSet()

            /** A setting span that only names the phone ("phone settings") is the settings home screen. */
            private val genericSettingNames =
                setOf("settings", "setting", "phone", "device", "system", "הגדרות", "טלפון", "הטלפון", "מכשיר", "המכשיר", "מערכת")

            fun toCommand(
                analysis: ModelAnalysis,
                text: String,
            ): VoiceCommand? {
                fun name(vararg kinds: String) =
                    analysis
                        .span(*kinds)
                        ?.text
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                return when (analysis.intent) {
                    "open_app" -> {
                        name("app")?.let(VoiceCommand::Open)
                    }

                    "open_setting" -> {
                        name("setting")?.let {
                            if (VoiceCommands.key(it) in genericSettingNames) VoiceCommand.DeviceSettings else VoiceCommand.Setting(it)
                        }
                    }

                    // Blink's own settings only when the words name Blink; "פתח הגדרות" is the phone's.
                    "open_launcher_settings" -> {
                        if (VoiceCommands.mentionsLauncher(text)) VoiceCommand.LauncherSettings else VoiceCommand.DeviceSettings
                    }

                    "open_device_settings" -> {
                        VoiceCommand.DeviceSettings
                    }

                    "call_contact" -> {
                        name("contact", "phone")?.let(VoiceCommand::Call)
                    }

                    "message_contact" -> {
                        name("contact", "phone")?.let { contact ->
                            val messenger = name("messenger")?.let(VoiceCommands::messenger)
                            if (messenger != null) VoiceCommand.Message(contact, messenger) else splitMessenger(contact)
                        }
                    }

                    "search_web" -> {
                        name("query")?.let(VoiceCommand::Search)
                    }

                    "take_selfie" -> {
                        VoiceCommand.Activity(VoiceActivity.Selfie)
                    }

                    "take_photo" -> {
                        VoiceCommand.Activity(VoiceActivity.Photo)
                    }

                    "record_video" -> {
                        VoiceCommand.Activity(VoiceActivity.Video)
                    }

                    // Time/duration spans are optional: "set an alarm" alone opens the clock's alarm screen.
                    // From the time words to the end: "12 בלילה" or "7 pm" keep their qualifier when
                    // the model marked only "12" or "7".
                    "set_alarm" -> {
                        val time =
                            analysis.span("time")?.let { span ->
                                text.takeIf { span.start in 0..it.length }?.substring(span.start)?.trim() ?: span.text
                            }
                        VoiceCommand.Activity(time?.takeIf(String::isNotBlank)?.let(VoiceActivities::alarm) ?: VoiceActivity.Alarm())
                    }

                    "set_timer" -> {
                        VoiceCommand.Activity(name("duration")?.let(VoiceActivities::timer) ?: VoiceActivity.Timer())
                    }

                    "flashlight_on" -> {
                        VoiceCommand.Activity(VoiceActivity.Flashlight(on = true))
                    }

                    "flashlight_off" -> {
                        VoiceCommand.Activity(VoiceActivity.Flashlight(on = false))
                    }

                    "home" -> {
                        VoiceCommand.Home
                    }

                    "help" -> {
                        VoiceCommand.Help
                    }

                    // The app span is kept only when it names a known app and is not the song/place itself.
                    "play_media" -> {
                        val query = name("query")
                        val app = name("app")?.takeIf { it != query }?.let(VoiceMediaCommands::mediaApp)
                        val (song, named) = query?.let(VoiceMediaCommands::splitMediaApp) ?: (null to null)
                        // "תשמיע לי מוזיקה" asks for anything, not a search for the word "music".
                        val specific = song?.takeIf { it.isNotEmpty() && VoiceCommands.key(it) !in anyMusic }
                        VoiceCommand.Play(specific, app ?: named)
                    }

                    "weather" -> {
                        VoiceCommand.Weather(name("query"))
                    }

                    "navigate" -> {
                        name("query")?.let { place ->
                            val (destination, named) = VoiceMediaCommands.splitNavigationApp(place)
                            val app = name("app")?.takeIf { it != place }?.let(VoiceMediaCommands::navigationApp) ?: named
                            destination.takeIf(String::isNotEmpty)?.let { VoiceCommand.Navigate(it, app) }
                        }
                    }

                    "find_nearby" -> {
                        name("query")?.let(VoiceCommand::Nearby)
                    }

                    "volume_up" -> {
                        VoiceCommand.Volume(VolumeChange.Up)
                    }

                    "volume_down" -> {
                        VoiceCommand.Volume(VolumeChange.Down)
                    }

                    "volume_mute" -> {
                        VoiceCommand.Volume(VolumeChange.Mute)
                    }

                    "ask_time" -> {
                        VoiceCommand.Question(VoiceQuestion.Time)
                    }

                    "ask_date" -> {
                        VoiceCommand.Question(VoiceQuestion.Date)
                    }

                    "ask_battery" -> {
                        VoiceCommand.Question(VoiceQuestion.Battery)
                    }

                    "ask_alarm" -> {
                        VoiceCommand.Question(VoiceQuestion.Alarm)
                    }

                    else -> {
                        null
                    }
                }
            }
        }
    }
