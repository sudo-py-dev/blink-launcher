package com.blink.launcher.core.prediction.voice

import com.blink.launcher.core.model.Messenger

/** A spoken answer to "Shall I…?" */
enum class VoiceAnswer { Yes, No, Unclear }

/** The answer, and anything said after it ("לא, תכבה את הפנס" → No + "תכבה את הפנס"). */
data class AnswerSplit(
    val answer: VoiceAnswer,
    val rest: String,
)

/** What a pending question is about, so a short correction can change just that part. */
sealed interface VoiceTopic {
    data object Alarm : VoiceTopic

    data object Timer : VoiceTopic

    data class Person(
        val call: Boolean,
        val messenger: Messenger? = null,
    ) : VoiceTopic

    data object Other : VoiceTopic
}

object VoiceAnswers {
    private fun k(s: String) = VoiceCommands.key(s)

    // Words that answer by themselves at the start ("כן, …", "no …"). Not "please"/"stop":
    // "please call mom" and "stop the flashlight" are commands, not answers.
    private val leadYes =
        listOf(
            "yes",
            "yeah",
            "yep",
            "yup",
            "sure",
            "ok",
            "okay",
            "do it",
            "go ahead",
            "correct",
            "of course",
            "כן",
            "כן כן",
            "בטח",
            "בטוח",
            "אוקיי",
            "אוקי",
            "יאללה",
            "סבבה",
            "אישור",
            "מאשר",
            "מאשרת",
            "נכון",
            "קדימה",
            "ברור",
        ).map(::k).toSet()
    private val leadNo =
        listOf(
            "no",
            "nope",
            "nah",
            "no thanks",
            "cancel",
            "never mind",
            "not now",
            "לא",
            "לא לא",
            "ביטול",
            "בטל",
            "תבטל",
            "תבטלי",
            "עזוב",
            "עזבי",
            "לא צריך",
            "לא עכשיו",
        ).map(::k).toSet()

    // Yes only when said alone: "בבקשה" / "please" / "go" as the whole answer.
    private val wholeYes = listOf("please", "go", "right", "do it please", "בבקשה", "תעשה", "תעשי", "תעשה את זה").map(::k).toSet()
    private val wholeNo = listOf("stop", "wait", "don't", "רגע", "חכה", "אל", "עצור").map(::k).toSet()

    // Hesitation before or between answer words, and joiners before the next command.
    private val fillers =
        listOf(
            "wait",
            "actually",
            "um",
            "uh",
            "hmm",
            "well",
            "רגע",
            "בעצם",
            "אה",
            "אממ",
            "טוב",
            "שנייה",
            "רגע אחד",
        ).map(::k).toSet()
    private val joiners =
        listOf(
            "and",
            "then",
            "and then",
            "also",
            "but",
            "instead",
            "rather",
            "just",
            "please",
            "thanks",
            "thank you",
            "so",
            "ואז",
            "וגם",
            "אבל",
            "במקום",
            "במקום זה",
            "בבקשה",
            "אז",
            "גם",
            "תודה",
            "עדיף",
        ).map(::k).toSet()
    private val trailing = listOf("instead", "please", "then", "במקום", "במקום זה", "בבקשה", "תודה").map(::k).toSet()

    /** Splits the leading yes/no (a "no" anywhere in it wins) from a new command said after it. */
    fun split(text: String): AnswerSplit {
        val raw = Regex("\\S+").findAll(text.trim()).map { it.value }.toList()
        val whole = k(text)
        if (whole in wholeYes) return AnswerSplit(VoiceAnswer.Yes, "")
        if (whole in wholeNo) return AnswerSplit(VoiceAnswer.No, "")
        var i = 0
        var yes = false
        var no = false
        while (i < raw.size) {
            val one = k(raw[i])
            val two = raw.getOrNull(i + 1)?.let { k(raw[i] + " " + it) }
            when {
                two != null && two in leadNo -> {
                    no = true
                    i += 2
                }

                two != null && two in leadYes -> {
                    yes = true
                    i += 2
                }

                one in leadNo -> {
                    no = true
                    i++
                }

                one in leadYes -> {
                    yes = true
                    i++
                }

                // Hesitation only counts between answer words ("no wait", "רגע, לא").
                one in fillers || one.isEmpty() -> {
                    i++
                }

                else -> {
                    break
                }
            }
        }
        // Answer words then a filler that was really the command's start: give the filler back.
        if (!yes && !no) i = 0
        while (i < raw.size && (yes || no)) {
            val two = raw.getOrNull(i + 1)?.let { k(raw[i] + " " + it) }
            when {
                two != null && two in joiners -> i += 2
                k(raw[i]) in joiners || k(raw[i]).isEmpty() -> i++
                else -> break
            }
        }
        val rest = raw.drop(i).toMutableList()
        // Hebrew glues "and" to the verb: "ותדליק" → "תדליק".
        if ((yes || no) && rest.isNotEmpty() && rest[0].length > 2 && rest[0][0] == 'ו' && rest[0][1] == 'ת') {
            rest[0] = rest[0].substring(1)
        }
        while (rest.isNotEmpty() && k(rest.last()) in trailing) rest.removeAt(rest.lastIndex)
        val answer =
            if (no) {
                VoiceAnswer.No
            } else if (yes) {
                VoiceAnswer.Yes
            } else {
                VoiceAnswer.Unclear
            }
        return AnswerSplit(answer, rest.joinToString(" ").trim(' ', ',', '.', '!', '?', ';', ':'))
    }

    fun parse(text: String): VoiceAnswer = split(text).answer

    private val personJoiners = listOf("to", "for", "with", "אל", "עם", "את").map(::k).toSet()

    /**
     * A short follow-up that changes only what was asked: "לא, בשמונה" for an alarm, "no, ten
     * minutes" for a timer, "לא, לאבא" for a call. A full command of its own is not a correction.
     */
    fun correction(
        topic: VoiceTopic,
        rest: String,
    ): VoiceCommand? {
        val words = Regex("\\S+").findAll(rest).map { it.value }.toList()
        if (words.isEmpty() || words.size > MAX_CORRECTION_WORDS) return null
        if (VoiceActivities.match(rest) != null || VoiceCommands.parse(rest) != VoiceCommand.Unknown) return null
        return when (topic) {
            VoiceTopic.Alarm -> {
                VoiceActivities.alarm(rest).takeIf { it.hour != null || it.inSeconds != null }?.let(VoiceCommand::Activity)
            }

            VoiceTopic.Timer -> {
                VoiceActivities.timer(rest).takeIf { it.seconds != null }?.let(VoiceCommand::Activity)
            }

            is VoiceTopic.Person -> {
                var name = words.dropWhile { k(it) in personJoiners }
                // "לאבא" → "אבא": the glued "to".
                if (name.isNotEmpty() && name[0].length > 2 && name[0][0] == 'ל') name = listOf(name[0].substring(1)) + name.drop(1)
                val person = name.joinToString(" ").trim(' ', ',', '.', '!', '?')
                when {
                    person.isEmpty() -> null
                    topic.call -> VoiceCommand.Call(person)
                    else -> VoiceCommand.Message(person, topic.messenger)
                }
            }

            VoiceTopic.Other -> {
                null
            }
        }
    }

    private const val MAX_CORRECTION_WORDS = 4
}
