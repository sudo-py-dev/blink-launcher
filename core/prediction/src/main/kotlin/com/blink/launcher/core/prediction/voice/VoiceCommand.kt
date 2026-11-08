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

    /** A greeting, a thank-you, "who are you", "how are you": answered aloud. */
    data class Chat(
        val kind: SmallTalk,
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

/** Normalization and entity matching for commands recognized by the on-device model. */
object VoiceCommands {
    fun key(text: String): String = TextNormalizer.words(text).joinToString(" ")

    /** Spoken padding around a command: "hey Blink, please open Maps now" → "open Maps". */
    private val leadingFillers =
        listOf(
            "hey blink",
            "hi blink",
            "hello blink",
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
