package com.blink.launcher.core.prediction.voice

import org.junit.Test
import kotlin.test.assertEquals

class VoiceQuestionsTest {
    private fun asked(text: String) = (VoiceCommands.parse(text) as? VoiceCommand.Question)?.question

    @Test fun commonQuestionsInEveryLanguage() {
        mapOf(
            "what time is it" to VoiceQuestion.Time,
            "Hey Blink, what's the time now?" to VoiceQuestion.Time,
            "מה השעה" to VoiceQuestion.Time,
            "היי בלינק מה השעה עכשיו" to VoiceQuestion.Time,
            "который час" to VoiceQuestion.Time,
            "quelle heure est-il" to VoiceQuestion.Time,
            "现在几点" to VoiceQuestion.Time,
            "what day is it today" to VoiceQuestion.Date,
            "מה התאריך היום" to VoiceQuestion.Date,
            "איזה יום היום" to VoiceQuestion.Date,
            "how much battery do I have" to VoiceQuestion.Battery,
            "כמה סוללה נשארה" to VoiceQuestion.Battery,
            "when is my next alarm" to VoiceQuestion.Alarm,
            "מתי השעון המעורר" to VoiceQuestion.Alarm,
            "what time is my alarm" to VoiceQuestion.Alarm,
        ).forEach { (text, question) -> assertEquals(question, asked(text), text) }
    }

    @Test fun nearMissesAreNotAnswered() {
        for (text in listOf(
            "what time is it in Tokyo",
            "what time does the pharmacy close",
            "מה השעה בטוקיו",
            "battery",
            "delete my alarm",
        )) {
            assertEquals(null, asked(text), text)
        }
        // "battery" alone is still the battery settings page.
        assertEquals(VoiceCommand.Setting("battery"), VoiceCommands.parse("battery settings"))
    }
}
