package com.blink.launcher.core.prediction.voice

/** Things to do rather than apps to open: "take a selfie", "set a timer for 5 minutes". */
sealed interface VoiceActivity {
    data object Selfie : VoiceActivity

    data object Photo : VoiceActivity

    data object Video : VoiceActivity

    /** [hour]/[minute] null: open the clock's new-alarm screen. */
    data class Alarm(
        val hour: Int? = null,
        val minute: Int? = null,
    ) : VoiceActivity

    /** [seconds] null: open the clock's timer screen. */
    data class Timer(
        val seconds: Int? = null,
    ) : VoiceActivity

    data class Flashlight(
        val on: Boolean,
    ) : VoiceActivity
}

/**
 * Recognizes a small fixed set of activities in Hebrew and English. Triggers are specific words
 * ("סלפי", "טיימר", "flashlight"), so "open Camera" stays an app launch. Anything negated
 * ("don't…", "אל…") is left alone.
 */
object VoiceActivities {
    private fun k(s: String) = VoiceCommands.key(s)

    private val negations = setOf("don't", "dont", "do not", "never", "אל", "אסור").map(::k).toSet()
    private val selfie = listOf("selfie", "selfy", "front camera", "סלפי", "מצלמה קדמית", "מצלמת סלפי", "המצלמה הקדמית").map(::k)
    private val shootVerbs =
        listOf(
            "take",
            "record",
            "film",
            "shoot",
            "capture",
            "start",
            "צלם",
            "תצלם",
            "צלמי",
            "תצלמי",
            "הקלט",
            "תקליט",
            "הקליטי",
            "לצלם",
        ).map(::k).toSet()
    private val videoWords = listOf("video", "וידאו", "וידיאו", "סרטון", "וידאו קליפ").map(::k)
    private val photoWords = listOf("photo", "picture", "pic", "תמונה", "צילום").map(::k)
    private val alarmWords = listOf("alarm", "wake me", "wake me up", "שעון מעורר", "מעורר", "השכמה", "תעיר אותי", "תעירי אותי").map(::k)
    private val timerWords = listOf("timer", "countdown", "טיימר", "טיימר של", "שעון עצר").map(::k)
    private val flashWords = listOf("flashlight", "flash light", "torch", "פנס", "הפנס").map(::k)
    private val offWords = listOf("off", "turn off", "switch off", "כבה", "תכבה", "תכבי", "כבי", "לכבות").map(::k).toSet()

    private val numberWords =
        mapOf(
            "one" to 1,
            "two" to 2,
            "three" to 3,
            "four" to 4,
            "five" to 5,
            "six" to 6,
            "seven" to 7,
            "eight" to 8,
            "nine" to 9,
            "ten" to 10,
            "fifteen" to 15,
            "twenty" to 20,
            "thirty" to 30,
            "forty" to 40,
            "forty five" to 45,
            "half an hour" to 30,
            "an hour" to 60,
            "a minute" to 1,
            "אחת" to 1,
            "אחד" to 1,
            "שתיים" to 2,
            "שתי" to 2,
            "שני" to 2,
            "שלוש" to 3,
            "שלושה" to 3,
            "ארבע" to 4,
            "ארבעה" to 4,
            "חמש" to 5,
            "חמישה" to 5,
            "שש" to 6,
            "שישה" to 6,
            "שבע" to 7,
            "שבעה" to 7,
            "שמונה" to 8,
            "תשע" to 9,
            "תשעה" to 9,
            "עשר" to 10,
            "עשרה" to 10,
            "רבע שעה" to 15,
            "חצי שעה" to 30,
            "עשרים" to 20,
            "שלושים" to 30,
        ).mapKeys { k(it.key) }

    private fun containsPhrase(
        text: String,
        phrase: String,
    ) = " $text ".contains(" $phrase ")

    private fun hasAny(
        text: String,
        phrases: Collection<String>,
    ) = phrases.any { containsPhrase(text, it) }

    fun match(input: String): VoiceActivity? {
        val text = k(VoiceCommands.stripFillers(input))
        if (text.isEmpty()) return null
        val words = text.split(' ')
        if (hasAny(text, negations)) return null
        val verb = words.any { it in shootVerbs }
        return when {
            hasAny(text, flashWords) -> {
                VoiceActivity.Flashlight(on = words.none { it in offWords } && !hasAny(text, offWords))
            }

            hasAny(text, selfie) -> {
                VoiceActivity.Selfie
            }

            hasAny(text, timerWords) -> {
                VoiceActivity.Timer(duration(text))
            }

            hasAny(text, alarmWords) -> {
                time(text).let { (h, m) -> VoiceActivity.Alarm(h, m) }
            }

            hasAny(text, videoWords) && (verb || containsPhrase(text, k("video camera")) || containsPhrase(text, k("מצלמת וידאו"))) -> {
                VoiceActivity.Video
            }

            hasAny(text, photoWords) && verb -> {
                VoiceActivity.Photo
            }

            else -> {
                null
            }
        }
    }

    /** "5 minutes", "חמש דקות", "half an hour", "שעה וחצי" → seconds; null when no length is said. */
    internal fun duration(text: String): Int? {
        // Whole phrases first: in "חצי שעה" the word "שעה" alone would mean a full hour.
        listOf("half an hour" to 1800, "half hour" to 1800, "חצי שעה" to 1800, "רבע שעה" to 900, "quarter of an hour" to 900)
            .firstOrNull { containsPhrase(text, k(it.first)) }
            ?.let { return it.second }
        val words = text.split(' ')
        var total = 0
        var found = false
        for ((i, word) in words.withIndex()) {
            val unit =
                when (word) {
                    "second", "seconds", "sec", "secs", "שניה", "שנייה", "שניות" -> 1
                    "minute", "minutes", "min", "mins", "דקה", "דקות" -> 60
                    "hour", "hours", "שעה", "שעות" -> 3600
                    else -> continue
                }
            val amount = numberBefore(words, i) ?: if (unit == 3600 || word in listOf("דקה", "שניה", "שנייה")) 1 else continue
            total += amount * unit
            found = true
        }
        words.indexOf(k("וחצי")).takeIf { it > 0 && found }?.let { total += if (words[it - 1] in listOf("שעה", "שעות")) 1800 else 30 }
        return total.takeIf { found && it in 1..(24 * 3600) }
    }

    private fun numberBefore(
        words: List<String>,
        unitIndex: Int,
    ): Int? {
        if (unitIndex == 0) return null
        words[unitIndex - 1].toIntOrNull()?.let { return it }
        if (unitIndex >= 2) numberWords["${words[unitIndex - 2]} ${words[unitIndex - 1]}"]?.let { return it }
        return numberWords[words[unitIndex - 1]]
    }

    /** "7", "7 30", "7:30" (normalized to "7 30"), "seven" → hour and minute; nulls when none is said. */
    internal fun time(text: String): Pair<Int?, Int?> {
        val words = text.split(' ')
        for ((i, word) in words.withIndex()) {
            val stripped = word.removePrefix("ב").removePrefix("ל")
            val hour = (word.toIntOrNull() ?: stripped.toIntOrNull() ?: numberWords[word]) ?: continue
            if (hour !in 0..23) continue
            val minute = words.getOrNull(i + 1)?.toIntOrNull()?.takeIf { it in 0..59 }
            val pm = words.any { it in listOf("pm", "בערב", "אחהצ", "אחר", "בלילה") } && hour in 1..11
            return (if (pm) hour + 12 else hour) to (minute ?: 0)
        }
        return null to null
    }
}

/** A spoken answer to "Shall I…?" */
enum class VoiceAnswer { Yes, No, Unclear }

object VoiceAnswers {
    private val yes =
        listOf(
            "yes",
            "yeah",
            "yep",
            "yup",
            "sure",
            "ok",
            "okay",
            "do it",
            "go",
            "go ahead",
            "please",
            "correct",
            "right",
            "כן",
            "כן כן",
            "בטח",
            "בטוח",
            "אוקיי",
            "אוקי",
            "יאללה",
            "סבבה",
            "תעשה",
            "תעשי",
            "אישור",
            "מאשר",
            "מאשרת",
            "נכון",
            "בבקשה",
            "קדימה",
        ).map(VoiceCommands::key).toSet()
    private val no =
        listOf(
            "no",
            "nope",
            "nah",
            "cancel",
            "stop",
            "don't",
            "dont",
            "never mind",
            "wait",
            "לא",
            "ביטול",
            "בטל",
            "תבטל",
            "תבטלי",
            "עזוב",
            "עזבי",
            "רגע",
            "חכה",
            "אל",
        ).map(VoiceCommands::key).toSet()

    fun parse(text: String): VoiceAnswer {
        val key = VoiceCommands.key(text)
        if (key.isEmpty()) return VoiceAnswer.Unclear
        val words = key.split(' ')
        // "No" wins over "yes": "לא, כן" or "yes… no wait" must not act.
        if (words.any { it in no } || key in no) return VoiceAnswer.No
        if (key in yes || words.first() in yes || (words.size <= 3 && words.any { it in yes })) return VoiceAnswer.Yes
        return VoiceAnswer.Unclear
    }
}
