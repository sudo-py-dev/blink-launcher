package com.blink.launcher.core.prediction.voice

/** Things to do rather than apps to open: "take a selfie", "set a timer for 5 minutes". */
sealed interface VoiceActivity {
    data object Selfie : VoiceActivity

    data object Photo : VoiceActivity

    data object Video : VoiceActivity

    /**
     * [hour]/[minute]: a clock time. [inSeconds]: relative ("in 40 minutes", "שעתיים מעכשיו"),
     * turned into a clock time when it runs. All null: open the clock's new-alarm screen.
     */
    data class Alarm(
        val hour: Int? = null,
        val minute: Int? = null,
        val inSeconds: Int? = null,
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
            "ארבעים" to 40,
            "חמישים" to 50,
            "eleven" to 11,
            "twelve" to 12,
            "fifty" to 50,
            "forty" to 40,
            "אחת עשרה" to 11,
            "אחד עשר" to 11,
            "שתים עשרה" to 12,
            "שתיים עשרה" to 12,
            "שנים עשר" to 12,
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
                alarm(text)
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
                    "second", "seconds", "sec", "secs", "שניה", "שנייה", "שניות" -> {
                        1
                    }

                    "minute", "minutes", "min", "mins", "דקה", "דקות" -> {
                        60
                    }

                    "hour", "hours", "שעה", "שעות" -> {
                        3600
                    }

                    // Hebrew dual forms carry their own "two".
                    in twoHours -> {
                        total += 7200
                        found = true
                        continue
                    }

                    in twoMinutes -> {
                        total += 120
                        found = true
                        continue
                    }

                    else -> {
                        continue
                    }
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
        val before = unprefixed(words[unitIndex - 1])
        before.toIntOrNull()?.let { return it }
        if (unitIndex >= 2) numberWords["${unprefixed(words[unitIndex - 2])} $before"]?.let { return it }
        return numberWords[before]
    }

    /** Hebrew glues ב/ל/ו to numbers ("בחמש", "ל7", "ועשרים"); only stripped when a number remains. */
    private fun unprefixed(word: String): String {
        if (word.length > 1 && word[0] in "בלו") {
            val rest = word.substring(1)
            if (rest.toIntOrNull() != null || rest in numberWords || rest in hourWords) return rest
        }
        return word
    }

    // Compared after key(): final letters are folded (ם→מ), so literals go through k() too.
    private val twoHours = setOf("שעתיים", "בשעתיים", "לשעתיים").map(::k).toSet()
    private val twoMinutes = setOf("דקותיים").map(::k).toSet()
    private val noonWords = setOf("noon", "צהריים").map(::k).toSet()
    private val hourWords = setOf("noon", "midnight", "צהריים", "בצהריים", "חצות").map(::k).toSet()
    private val pmWords = listOf("pm", "p m", "בערב", "אחהצ", "אחר הצהריים", "evening", "afternoon", "tonight").map(::k)
    private val nightWords = listOf("בלילה", "at night").map(::k)
    private val relativeWords = listOf("from now", "מעכשיו", "בעוד", "in").map(::k)

    /** An alarm from what was said, or from the time words the model found ("בחמש בבוקר"). */
    fun alarm(text: String): VoiceActivity.Alarm {
        val t = k(text)
        val words = t.split(' ')
        // "in 40 minutes" / "בעוד שעתיים" / "שעתיים מעכשיו": relative to now.
        val relative = hasAny(t, relativeWords.filter { it != "in" }) || (words.contains("in") && duration(t) != null)
        if (relative) duration(t)?.let { return VoiceActivity.Alarm(inSeconds = it) }
        val (h, m) = time(t)
        return VoiceActivity.Alarm(h, m)
    }

    /** A timer from what was said, or from the duration words the model found. */
    fun timer(text: String): VoiceActivity.Timer = VoiceActivity.Timer(duration(k(text)))

    /** "7", "7 30", "seven thirty", "שבע וחצי", "בחמש בבוקר", "8 pm", "noon" → hour (0-23) and minute. */
    internal fun time(text: String): Pair<Int?, Int?> {
        val words = text.split(' ').map(::unprefixed)
        if (words.any { it in noonWords } && words.none { it.toIntOrNull() != null || it in numberWords }) return 12 to 0
        if (words.any { it in listOf("midnight", "חצות") }) return 0 to 0
        for ((i, word) in words.withIndex()) {
            // Two-word numbers ("שתים עשרה", "לשתים עשרה"): the prefix sits on the first word.
            val loose = if (word.length > 1 && word[0] in "בלו") word.substring(1) else word
            val pair = words.getOrNull(i + 1)?.let { numberWords["$word $it"] ?: numberWords["$loose $it"] }
            val hour = word.toIntOrNull() ?: pair ?: numberWords[word] ?: continue
            if (hour !in 0..23) continue
            val next = i + if (pair != null) 2 else 1
            val after = words.getOrNull(next)
            val minute =
                when {
                    after == null -> 0

                    after.toIntOrNull() != null -> after.toInt().takeIf { it in 0..59 } ?: 0

                    after in listOf("וחצי", "half", "thirty") -> 30

                    after in listOf("ורבע", "fifteen", "quarter") -> 15

                    after == "forty" && words.getOrNull(next + 1) == "five" -> 45

                    after in numberWords && numberWords.getValue(
                        after,
                    ) in 1..59 && after !in listOf("am", "pm") -> numberWords.getValue(after)

                    else -> 0
                }
            // "11 בלילה" is 23:00 but "2 בלילה" stays 2:00; "2 בצהריים" is 14:00.
            val pm =
                (hasAny(text, pmWords) && hour in 1..11) || (hasAny(text, nightWords) && hour in 6..11) ||
                    (containsPhrase(text, k("בצהריים")) && hour in 1..5)
            return (if (pm) hour + 12 else hour) to minute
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
