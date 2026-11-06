package com.blink.launcher.core.prediction.voice

import com.blink.launcher.core.model.Messenger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceAnswersTest {
    private fun split(text: String) = VoiceAnswers.split(text)

    @Test fun plainAnswers() {
        assertEquals(AnswerSplit(VoiceAnswer.Yes, ""), split("כן"))
        assertEquals(AnswerSplit(VoiceAnswer.Yes, ""), split("כן בבקשה"))
        assertEquals(AnswerSplit(VoiceAnswer.Yes, ""), split("Yes please"))
        assertEquals(AnswerSplit(VoiceAnswer.Yes, ""), split("בבקשה"))
        assertEquals(AnswerSplit(VoiceAnswer.No, ""), split("לא תודה"))
        assertEquals(AnswerSplit(VoiceAnswer.No, ""), split("yes no wait"))
        assertEquals(AnswerSplit(VoiceAnswer.No, ""), split("רגע"))
    }

    @Test fun noThenANewCommand() {
        // The example: asked "turn on the flashlight?", answered "no, turn it off".
        assertEquals(AnswerSplit(VoiceAnswer.No, "תכבה את הפנס"), split("לא, תכבה את הפנס"))
        assertEquals(AnswerSplit(VoiceAnswer.No, "turn off the flashlight"), split("no, turn off the flashlight instead"))
        assertEquals(AnswerSplit(VoiceAnswer.No, "תתקשר לאבא"), split("לא רגע, תתקשר לאבא במקום"))
    }

    @Test fun yesThenAnotherCommand() {
        assertEquals(AnswerSplit(VoiceAnswer.Yes, "תפתח וואטסאפ"), split("כן ואז תפתח וואטסאפ"))
        assertEquals(AnswerSplit(VoiceAnswer.Yes, "תדליק את הפנס"), split("כן ותדליק את הפנס"))
        assertEquals(AnswerSplit(VoiceAnswer.Yes, "open Spotify"), split("yeah and then open Spotify"))
    }

    @Test fun commandsAreNotAnswers() {
        // "stop" and "please" start commands; they are answers only when said alone.
        assertEquals(AnswerSplit(VoiceAnswer.Unclear, "stop the flashlight"), split("stop the flashlight"))
        assertEquals(AnswerSplit(VoiceAnswer.Unclear, "please call mom"), split("please call mom"))
        assertEquals(AnswerSplit(VoiceAnswer.Unclear, "תתקשר לאמא"), split("תתקשר לאמא"))
        // "וואטסאפ" keeps its first letter: only "ו" before an imperative "ת…" is "and".
        assertEquals(AnswerSplit(VoiceAnswer.Yes, "וואטסאפ"), split("כן וואטסאפ"))
    }

    @Test fun corrections() {
        assertEquals(VoiceCommand.Activity(VoiceActivity.Alarm(8, 0)), VoiceAnswers.correction(VoiceTopic.Alarm, "בשמונה"))
        assertEquals(VoiceCommand.Activity(VoiceActivity.Alarm(20, 30)), VoiceAnswers.correction(VoiceTopic.Alarm, "make it 8:30 pm"))
        assertEquals(VoiceCommand.Activity(VoiceActivity.Timer(600)), VoiceAnswers.correction(VoiceTopic.Timer, "10 minutes"))
        assertEquals(VoiceCommand.Call("אבא"), VoiceAnswers.correction(VoiceTopic.Person(call = true), "לאבא"))
        assertEquals(VoiceCommand.Call("Dana"), VoiceAnswers.correction(VoiceTopic.Person(call = true), "to Dana"))
        assertEquals(
            VoiceCommand.Message("אמא", Messenger.WhatsApp),
            VoiceAnswers.correction(VoiceTopic.Person(call = false, messenger = Messenger.WhatsApp), "לאמא"),
        )
    }

    @Test fun fullCommandsAreNotCorrections() {
        assertNull(VoiceAnswers.correction(VoiceTopic.Alarm, "תפתח וואטסאפ"))
        assertNull(VoiceAnswers.correction(VoiceTopic.Person(call = true), "תדליק פנס"))
        assertNull(VoiceAnswers.correction(VoiceTopic.Timer, "מה השעה"))
        assertNull(VoiceAnswers.correction(VoiceTopic.Other, "בשמונה"))
    }
}
