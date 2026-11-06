package com.blink.launcher.core.prediction.search

import com.blink.launcher.core.prediction.voice.VoiceCommands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class HebrewSpellingTest {
    @Test fun vowelLettersFold() {
        // Speech wrote "אישתי"; the contact is saved as "אשתי".
        assertEquals(TextNormalizer.spelling("אשתי"), TextNormalizer.spelling("אישתי"))
        assertEquals(TextNormalizer.spelling("ויקי"), TextNormalizer.spelling("וויקי"))
        assertEquals(TextNormalizer.spelling("שולחן"), TextNormalizer.spelling("שלחן"))
        assertEquals(TextNormalizer.spelling("מיכאל"), TextNormalizer.spelling("מכאל"))
    }

    @Test fun firstAndLastLettersStay() {
        // "דני" and "דן" are different names; the final yod is kept.
        assertNotEquals(TextNormalizer.spelling("דני"), TextNormalizer.spelling("דן"))
        assertEquals("ורד", TextNormalizer.spelling("ורד"))
    }

    @Test fun otherScriptsUnchanged() {
        assertEquals("david", TextNormalizer.spelling("David"))
    }

    @Test fun voiceMatchesFindSavedSpelling() {
        val contacts = listOf("אשתי", "אמא", "דני כהן")
        assertEquals(listOf("אשתי"), VoiceCommands.matches("אישתי", contacts) { it })
        assertEquals(listOf("אשתי"), VoiceCommands.exact("אישתי", contacts) { it })
        assertEquals(listOf("דני כהן"), VoiceCommands.matches("דני", contacts) { it })
    }
}
