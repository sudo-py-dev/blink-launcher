package com.blink.launcher.core.prediction.voice

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class VoiceCommandsTest {
    @Test fun exactMatchWinsButAmbiguityIsPreserved() {
        val apps = listOf("Maps", "Maps Go", "YouTube", "YouTube Music")
        assertEquals(listOf("Maps"), VoiceCommands.matches("maps", apps) { it })
        assertEquals(listOf("YouTube"), VoiceCommands.matches("you tube", apps) { it })
        assertEquals(listOf("YouTube", "YouTube Music"), VoiceCommands.matches("you", apps) { it })
        assertTrue(VoiceCommands.matches("m", apps) { it }.isEmpty())
        assertTrue(VoiceCommands.matches("", apps) { it }.isEmpty())
    }

    @Test fun exactOnlyMatchesWholeNames() {
        val apps = listOf("Maps", "Maps Go", "WhatsApp")
        assertEquals(listOf("WhatsApp"), VoiceCommands.exact("whats app", apps) { it })
        assertTrue(VoiceCommands.exact("map", apps) { it }.isEmpty())
    }

    @Test fun hebrewNamesSoundLikeTheWholeLatinLabel() {
        assertTrue(VoiceCommands.soundsLike("נטפליקס", "Netflix"))
        assertTrue(VoiceCommands.soundsLike("ספוטיפיי", "Spotify"))
        assertTrue(VoiceCommands.soundsLike("טיק טוק", "TikTok"))
        // A prefix is not enough to open an app by itself, and Latin speech uses the label.
        assertTrue(!VoiceCommands.soundsLike("נטפ", "Netflix"))
        assertTrue(!VoiceCommands.soundsLike("נטפליקס", "Netflix Kids"))
        assertTrue(!VoiceCommands.soundsLike("netflix", "Netflix"))
    }

    @Test fun hebrewNamesOfCommonAppsSoundLikeTheirLabels() {
        mapOf(
            "יוטיוב" to "YouTube",
            "ווייז" to "Waze",
            "גוגל" to "Google",
            "פייסבוק" to "Facebook",
            "קנבה" to "Canva",
            "מוביט" to "Moovit",
            "סנאפצ׳ט" to "Snapchat",
            "צ׳אט ג׳י פי טי" to "ChatGPT",
            "דיסני פלוס" to "Disney+",
            "יוטיוב מיוזיק" to "YouTube Music",
            "כרום" to "Chrome",
            "אינסטגרם" to "Instagram",
            "זום" to "Zoom",
            "אובר" to "Uber",
        ).forEach { (said, label) -> assertTrue(VoiceCommands.soundsLike(said, label), "$said ~ $label") }
    }

    @Test fun anExactSoundBeatsAFoldedOne() {
        assertEquals(VoiceCommands.SOUND_EXACT, VoiceCommands.soundMatch("ויבר", "Viber"))
        assertEquals(VoiceCommands.SOUND_CLOSE, VoiceCommands.soundMatch("ויבר", "Uber"))
        assertEquals(VoiceCommands.SOUND_EXACT, VoiceCommands.soundMatch("זום", "Zoom"))
        assertEquals(0, VoiceCommands.soundMatch("זום", "Spotify"))
        assertEquals(0, VoiceCommands.soundMatch("יוטיוב", "Twitter"))
    }
}
