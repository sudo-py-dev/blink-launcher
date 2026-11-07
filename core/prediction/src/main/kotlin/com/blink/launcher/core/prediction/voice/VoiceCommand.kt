package com.blink.launcher.core.prediction.voice

import com.blink.launcher.core.model.Messenger
import com.blink.launcher.core.prediction.search.Phonetic
import com.blink.launcher.core.prediction.search.TextNormalizer

sealed interface VoiceCommand {
    data class Open(
        val name: String,
    ) : VoiceCommand

    data class Setting(
        val name: String,
    ) : VoiceCommand

    data class Call(
        val name: String,
    ) : VoiceCommand

    data class Message(
        val name: String,
        val messenger: Messenger? = null,
    ) : VoiceCommand

    data class Search(
        val query: String,
    ) : VoiceCommand

    data object DeviceSettings : VoiceCommand

    data object LauncherSettings : VoiceCommand

    data object Home : VoiceCommand

    data object Help : VoiceCommand

    /** A question the phone answers itself: the time, the date, the battery, the next alarm. */
    data class Question(
        val question: VoiceQuestion,
    ) : VoiceCommand

    /** A song, artist or video; [query] null plays anything ("play some music"). */
    data class Play(
        val query: String?,
        val app: MediaApp? = null,
    ) : VoiceCommand

    /** The weather where the user is, or in [place]. */
    data class Weather(
        val place: String?,
    ) : VoiceCommand

    data class Navigate(
        val destination: String,
        val app: NavigationApp? = null,
    ) : VoiceCommand

    /** Places of a kind around the user ("pharmacy", "מסעדות"). */
    data class Nearby(
        val place: String,
    ) : VoiceCommand

    data class Volume(
        val change: VolumeChange,
    ) : VoiceCommand

    /** Something to do rather than open: a selfie, a timer, the flashlight. */
    data class Activity(
        val activity: VoiceActivity,
    ) : VoiceCommand

    data object Unknown : VoiceCommand
}

/** Fixed grammar. Unrecognized text never turns into a call, a web search, or another action. */
object VoiceCommands {
    fun key(text: String): String = TextNormalizer.words(text).joinToString(" ")

    private val launcherSettingsPhrases =
        listOf(
            "launcher settings",
            "open launcher settings",
            "blink settings",
            "open blink settings",
            "הגדרות המשגר",
            "הגדרות בלינק",
            "פתח הגדרות בלינק",
        ).map(::key)

    /** The phone's own settings screen; "settings" alone never means Blink's settings. */
    private val deviceSettingsPhrases =
        listOf(
            "settings",
            "open settings",
            "open the settings",
            "go to settings",
            "phone settings",
            "open phone settings",
            "open the phone settings",
            "device settings",
            "system settings",
            "settings app",
            "הגדרות",
            "פתח הגדרות",
            "תפתח הגדרות",
            "תפתחי הגדרות",
            "פתח את ההגדרות",
            "תפתח את ההגדרות",
            "פתיחת הגדרות",
            "הגדרות הטלפון",
            "הגדרות טלפון",
            "הגדרות של הטלפון",
            "הגדרות המכשיר",
            "הגדרות מערכת",
            "תכנס להגדרות",
            "תעבור להגדרות",
        ).map(::key)

    /** Words that name Blink itself ("הגדרות בלינק", "launcher settings"); without one, settings are the phone's. */
    private val launcherWords =
        listOf("blink", "launcher", "בלינק", "משגר", "לאנצר", "מסך הבית", "home screen", "лаунчер", "lanceur", "启动器", "桌面")

    /** A leading wake word ("היי בלינק, פתח הגדרות") does not count; "Blink settings" alone does. */
    fun mentionsLauncher(text: String): Boolean {
        if (key(text) in launcherSettingsPhrases) return true
        val lower = stripFillers(text).lowercase()
        return launcherWords.any { it in lower }
    }

    /** Spoken padding around a command: "hey Blink, please open Maps now" → "open Maps". */
    private val leadingFillers =
        listOf(
            "hey blink",
            "ok blink",
            "okay blink",
            "blink",
            "please",
            "can you",
            "could you",
            "would you",
            "i want to",
            "i would like to",
            "i d like to",
            "היי בלינק",
            "בלינק",
            "בבקשה",
            "אפשר",
        ).map(::key).sortedByDescending { it.length }
    private val trailingFillers = listOf("please", "for me", "now", "בבקשה", "עכשיו").map(::key)

    fun stripFillers(input: String): String {
        val words = Regex("\\S+").findAll(input.trim()).map { it.value }.toMutableList()
        var changed = true
        while (changed && words.isNotEmpty()) {
            changed = false
            for (filler in leadingFillers) {
                val n = filler.split(' ').size
                if (words.size > n && key(words.take(n).joinToString(" ")) == filler) {
                    repeat(n) { words.removeAt(0) }
                    changed = true
                    break
                }
            }
            for (filler in trailingFillers) {
                val n = filler.split(' ').size
                if (words.size > n && key(words.takeLast(n).joinToString(" ")) == filler) {
                    repeat(n) { words.removeAt(words.lastIndex) }
                    changed = true
                    break
                }
            }
        }
        return words.joinToString(" ")
    }

    private val messengers =
        mapOf(
            "whatsapp business" to Messenger.WhatsAppBusiness,
            "whatsapp" to Messenger.WhatsApp,
            "whats app" to Messenger.WhatsApp,
            "וואטסאפ" to Messenger.WhatsApp,
            "telegram x" to Messenger.TelegramX,
            "telegram web" to Messenger.TelegramWeb,
            "telegram" to Messenger.Telegram,
            "טלגרם" to Messenger.Telegram,
            "signal" to Messenger.Signal,
            "סיגנל" to Messenger.Signal,
        )

    /** The messenger a spoken name refers to ("WhatsApp", "טלגרם"), or null. */
    fun messenger(name: String): Messenger? =
        // Spaces ignored: "WhatsApp Business" normalizes to "whats app business".
        key(name).replace(" ", "").let { wanted -> messengers.entries.firstOrNull { key(it.key).replace(" ", "") == wanted }?.value }

    private fun resolveMessage(name: String): VoiceCommand.Message {
        for ((alias, messenger) in messengers) {
            for (separator in listOf(" on ", " via ", " using ", " ב", " דרך ")) {
                val suffix = separator + key(alias)
                if (key(name).endsWith(suffix)) {
                    val person = key(name).removeSuffix(suffix).trim()
                    if (person.isNotEmpty()) return VoiceCommand.Message(person, messenger)
                }
            }
        }
        return VoiceCommand.Message(name)
    }

    fun parse(input: String): VoiceCommand {
        // "Blink settings" names Blink itself; check it before "blink" is stripped as a wake word.
        if (key(input) in launcherSettingsPhrases) return VoiceCommand.LauncherSettings
        val raw = stripFillers(input)
        val text = key(raw)
        if (text in listOf("home", "go home", "cancel", "בית", "מסך הבית", "בטל", "ביטול")) return VoiceCommand.Home
        if (text in listOf("help", "commands", "עזרה", "פקודות")) return VoiceCommand.Help
        VoiceQuestions.match(raw)?.let { return VoiceCommand.Question(it) }
        VoiceMediaCommands.match(raw)?.let { return it }
        if (text in deviceSettingsPhrases) return VoiceCommand.DeviceSettings
        if (text in launcherSettingsPhrases) return VoiceCommand.LauncherSettings
        val setting = { s: String -> VoiceCommand.Setting(s) }
        val call = { s: String -> VoiceCommand.Call(s) }
        val message = { s: String -> VoiceCommand.Message(s) }
        val open = { s: String -> VoiceCommand.Open(s) }
        val prefixes =
            listOf(
                "open settings for" to setting,
                "settings for" to setting,
                "הגדרות של" to setting,
                // Blink cannot flip system toggles; these open the setting's own page or panel.
                "turn on" to setting,
                "turn off" to setting,
                "switch on" to setting,
                "switch off" to setting,
                "enable" to setting,
                "disable" to setting,
                "הפעל את" to setting,
                "הפעל" to setting,
                "תפעיל" to setting,
                "הדלק" to setting,
                "תדליק" to setting,
                "כבה" to setting,
                "תכבה" to setting,
                // Spoken Hebrew mostly uses the future form ("תתקשר"), often feminine ("תתקשרי").
                "תתקשר אל" to call,
                "תתקשרי אל" to call,
                "תתקשר ל" to call,
                "תתקשרי ל" to call,
                "התקשרי ל" to call,
                "תתקשר" to call,
                "תתקשרי" to call,
                "התקשרי" to call,
                "תחייג ל" to call,
                "תחייג" to call,
                "חייגי" to call,
                "תשלח הודעה ל" to message,
                "תשלחי הודעה ל" to message,
                "שלחי הודעה ל" to message,
                "תשלח הודעה" to message,
                "שלחי הודעה" to message,
                "תחפש" to { s: String -> VoiceCommand.Search(s) },
                "חפשי" to { s: String -> VoiceCommand.Search(s) },
                "תפתח את" to open,
                "תפתחי את" to open,
                "פתחי את" to open,
                "תפתח" to open,
                "תפתחי" to open,
                "פתחי" to open,
                "start" to open,
                "go to" to open,
                "call" to { s: String -> VoiceCommand.Call(s) },
                "dial" to { s: String -> VoiceCommand.Call(s) },
                "התקשר אל" to { s: String -> VoiceCommand.Call(s) },
                "התקשר ל" to { s: String -> VoiceCommand.Call(s) },
                "התקשר" to { s: String -> VoiceCommand.Call(s) },
                "חייג" to { s: String -> VoiceCommand.Call(s) },
                "send a message to" to message,
                "send a text to" to message,
                "send text to" to message,
                "text message to" to message,
                "message to" to message,
                "look up" to { s: String -> VoiceCommand.Search(s) },
                "find" to { s: String -> VoiceCommand.Search(s) },
                "take me to" to open,
                "bring up" to open,
                "send message to" to { s: String -> VoiceCommand.Message(s) },
                "message" to { s: String -> VoiceCommand.Message(s) },
                "text" to { s: String -> VoiceCommand.Message(s) },
                "שלח הודעה ל" to { s: String -> VoiceCommand.Message(s) },
                "שלח הודעה" to { s: String -> VoiceCommand.Message(s) },
                "search for" to { s: String -> VoiceCommand.Search(s) },
                "search" to { s: String -> VoiceCommand.Search(s) },
                "חפש" to { s: String -> VoiceCommand.Search(s) },
                "launch" to { s: String -> VoiceCommand.Open(s) },
                "open" to { s: String -> VoiceCommand.Open(s) },
                "פתח את" to { s: String -> VoiceCommand.Open(s) },
                "פתח" to { s: String -> VoiceCommand.Open(s) },
                "פתיחת" to { s: String -> VoiceCommand.Open(s) },
            )
        for ((prefix, make) in prefixes) {
            val normalizedPrefix = key(prefix)
            val attachedHebrew = normalizedPrefix.endsWith(" ל") && text.startsWith(normalizedPrefix)
            if (!text.startsWith("$normalizedPrefix ") && !attachedHebrew) continue
            val glued = attachedHebrew && !text.startsWith("$normalizedPrefix ")
            val wordsToSkip = normalizedPrefix.split(' ').size - if (glued) 1 else 0
            var name =
                Regex("[\\p{L}\\p{N}\\p{M}]+")
                    .findAll(raw)
                    .drop(wordsToSkip)
                    .joinToString(" ") { it.value.lowercase() }
            if (glued) name = name.removePrefix("ל")
            if (name.isEmpty()) return VoiceCommand.Unknown
            if (make(name) is VoiceCommand.Open && name.endsWith(" settings")) {
                return VoiceCommand.Setting(name.removeSuffix(" settings"))
            }
            if (make(name) is VoiceCommand.Open && name.startsWith(key("הגדרות") + " ")) {
                return VoiceCommand.Setting(name.removePrefix(key("הגדרות") + " "))
            }
            val command = make(name)
            if ('+' in raw && name.any(Char::isDigit) && name.all { it.isDigit() || it == ' ' }) {
                if (command is VoiceCommand.Call) return VoiceCommand.Call("+" + name.replace(" ", ""))
                if (command is VoiceCommand.Message) return VoiceCommand.Message("+" + name.replace(" ", ""))
            }
            return if (command is VoiceCommand.Message) resolveMessage(command.name) else command
        }
        // "Wi-Fi settings" / "הגדרות בלוטוס" without a verb.
        val settingsWord = key("settings")
        if (text.endsWith(" $settingsWord")) return VoiceCommand.Setting(text.removeSuffix(" $settingsWord"))
        val hebrewSettings = key("הגדרות")
        if (text.startsWith("$hebrewSettings ")) return VoiceCommand.Setting(text.removePrefix("$hebrewSettings "))
        return VoiceCommand.Unknown
    }

    /**
     * A Hebrew rendering of a whole Latin name: "נטפליקס" is Netflix, "יוטיוב" is YouTube,
     * "פייסבוק" is Facebook. The whole sound skeleton must match (not just a prefix, as in typed
     * search); long names may differ by one sound. The caller acts only when one app matches.
     */
    fun soundsLike(
        spoken: String,
        label: String,
    ): Boolean = soundMatch(spoken, label) > 0

    /**
     * How well [spoken] sounds like [label]: [SOUND_EXACT] when the sound skeletons are equal,
     * [SOUND_CLOSE] when they meet only after folding b/v and z/s or differ by one sound in a long
     * name, 0 otherwise. Callers prefer the exact tier: "ויבר" is Viber, not Uber.
     */
    fun soundMatch(
        spoken: String,
        label: String,
    ): Int {
        val heard = TextNormalizer.normalize(spoken)
        if (!Phonetic.hasHebrew(heard)) return 0
        val skeleton = Phonetic.hebrewSkeleton(heard)
        if (skeleton.length < MIN_SOUND_SKELETON) return 0
        // "Disney+" is said "דיסני פלוס"; "ch" is k (Chrome) or tsh (ChatGPT).
        val name = TextNormalizer.normalize(label.replace("+", " plus"))
        val spellings = listOf(name, name.replace("ch", "tsh"))
        if (spellings.any { Phonetic.latinSkeleton(it) == skeleton }) return SOUND_EXACT
        val folded = Phonetic.fold(skeleton)
        val close =
            Phonetic.latinReadings(name).any {
                it == folded || (minOf(it.length, folded.length) >= NEAR_MATCH_LENGTH && oneEditApart(it, folded))
            }
        return if (close) SOUND_CLOSE else 0
    }

    const val SOUND_EXACT = 2
    const val SOUND_CLOSE = 1

    private const val MIN_SOUND_SKELETON = 2
    private const val NEAR_MATCH_LENGTH = 5

    private fun oneEditApart(
        a: String,
        b: String,
    ): Boolean {
        if (kotlin.math.abs(a.length - b.length) > 1) return false
        var i = 0
        var j = 0
        var edits = 0
        while (i < a.length && j < b.length) {
            if (a[i] == b[j]) {
                i++
                j++
                continue
            }
            if (++edits > 1) return false
            when {
                a.length > b.length -> {
                    i++
                }

                a.length < b.length -> {
                    j++
                }

                else -> {
                    i++
                    j++
                }
            }
        }
        return edits + (a.length - i) + (b.length - j) <= 1
    }

    /** Spaces ignored and Hebrew spelling variants folded ("אישתי" = "אשתי"). */
    fun spellingKey(text: String): String = TextNormalizer.spellingKey(text).replace(" ", "")

    /** Only names that equal [name] (spaces and Hebrew spelling variants ignored): safe to act on. */
    fun <T> exact(
        name: String,
        items: List<T>,
        label: (T) -> String,
    ): List<T> {
        val compact = key(name).replace(" ", "")
        if (compact.isEmpty()) return emptyList()
        val exact = items.filter { key(label(it)).replace(" ", "") == compact }
        if (exact.isNotEmpty()) return exact
        val spelled = spellingKey(name)
        return items.filter { spellingKey(label(it)) == spelled }
    }

    /** Exact names win; otherwise return every prefix/substring match for an explicit choice. */
    fun <T> matches(
        name: String,
        items: List<T>,
        label: (T) -> String,
    ): List<T> {
        val query = key(name)
        if (query.isEmpty()) return emptyList()
        val compact = query.replace(" ", "")
        val exact = items.filter { key(label(it)).replace(" ", "") == compact }
        if (exact.isNotEmpty()) return exact
        val spelled = spellingKey(name)
        val sameSpelling = items.filter { spellingKey(label(it)) == spelled }
        if (sameSpelling.isNotEmpty()) return sameSpelling
        if (compact.length < 2) return emptyList()
        val spelledWords = TextNormalizer.spellingKey(name)
        return items.filter {
            key(label(it)).contains(query) || key(label(it)).replace(" ", "").startsWith(compact) ||
                TextNormalizer.spellingKey(label(it)).contains(spelledWords) || spellingKey(label(it)).startsWith(spelled)
        }
    }
}
