package com.blink.launcher.core.prediction.voice

import com.blink.launcher.core.model.Messenger
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class VoiceCommandsTest {
    @Test fun messagingAppAndConversationalCommands() {
        assertEquals(VoiceCommand.Message("alex", Messenger.WhatsApp), VoiceCommands.parse("send a message to Alex on WhatsApp"))
        assertEquals(VoiceCommand.Message("דני", Messenger.Telegram), VoiceCommands.parse("שלח הודעה לדני בטלגרם"))
        assertEquals(
            VoiceCommand.Message("alex", Messenger.WhatsAppBusiness),
            VoiceCommands.parse("text Alex via WhatsApp Business"),
        )
        assertEquals(VoiceCommand.Open("maps"), VoiceCommands.parse("take me to Maps"))
        assertEquals(VoiceCommand.Search("coffee"), VoiceCommands.parse("look up coffee"))
    }

    @Test fun appAndSettingGrammar() {
        assertEquals(VoiceCommand.Open("you tube"), VoiceCommands.parse("Open You Tube!"))
        assertEquals(VoiceCommand.Setting("bluetooth"), VoiceCommands.parse("open Bluetooth settings"))
        assertEquals(VoiceCommand.DeviceSettings, VoiceCommands.parse("open settings"))
        assertEquals(VoiceCommand.LauncherSettings, VoiceCommands.parse("open blink settings"))
    }

    @Test fun communicationAndSearchAreExplicit() {
        assertEquals(VoiceCommand.Call("alex"), VoiceCommands.parse("call Alex"))
        assertEquals(VoiceCommand.Message("alex"), VoiceCommands.parse("send message to Alex"))
        assertEquals(VoiceCommand.Search("maps"), VoiceCommands.parse("search for Maps"))
        assertEquals(VoiceCommand.Unknown, VoiceCommands.parse("delete all apps"))
        assertEquals(VoiceCommand.Unknown, VoiceCommands.parse("call"))
        assertEquals(VoiceCommand.Unknown, VoiceCommands.parse("Alex"))
    }

    @Test fun internationalNumbersKeepTheirPrefix() {
        assertEquals(VoiceCommand.Call("+972501234567"), VoiceCommands.parse("call +972 50 1234567"))
    }

    @Test fun hebrewAndWhitespace() {
        assertEquals(VoiceCommand.Open("מפות"), VoiceCommands.parse("  פתח את   מפות  "))
        assertEquals(VoiceCommand.Call("דני"), VoiceCommands.parse("התקשר אל דני"))
        assertEquals(VoiceCommand.Setting("בלוטוס"), VoiceCommands.parse("פתח הגדרות בלוטוס"))
        assertEquals(VoiceCommand.Message("דני"), VoiceCommands.parse("שלח הודעה לדני"))
        assertEquals(VoiceCommand.Call("דן"), VoiceCommands.parse("התקשר אל דן"))
        assertEquals(VoiceCommand.Home, VoiceCommands.parse("ביטול"))
    }

    @Test fun exactMatchWinsButAmbiguityIsPreserved() {
        val apps = listOf("Maps", "Maps Go", "YouTube", "YouTube Music")
        assertEquals(listOf("Maps"), VoiceCommands.matches("maps", apps) { it })
        assertEquals(listOf("YouTube"), VoiceCommands.matches("you tube", apps) { it })
        assertEquals(listOf("YouTube", "YouTube Music"), VoiceCommands.matches("you", apps) { it })
        assertTrue(VoiceCommands.matches("m", apps) { it }.isEmpty())
        assertTrue(VoiceCommands.matches("", apps) { it }.isEmpty())
    }

    @Test fun spokenPaddingIsIgnored() {
        assertEquals(VoiceCommand.Open("whatsapp"), VoiceCommands.parse("Hey Blink, please open WhatsApp"))
        assertEquals(VoiceCommand.Open("maps"), VoiceCommands.parse("can you open maps for me"))
        assertEquals(VoiceCommand.LauncherSettings, VoiceCommands.parse("Blink settings"))
        assertEquals(VoiceCommand.Open("מפות"), VoiceCommands.parse("בבקשה תפתח את מפות"))
    }

    @Test fun hebrewFutureAndFeminineForms() {
        assertEquals(VoiceCommand.Call("אמא"), VoiceCommands.parse("תתקשרי לאמא"))
        assertEquals(VoiceCommand.Call("דני"), VoiceCommands.parse("תתקשר לדני"))
        assertEquals(VoiceCommand.Message("דני"), VoiceCommands.parse("תשלח הודעה לדני"))
        assertEquals(VoiceCommand.Open("וואטסאפ"), VoiceCommands.parse("תפתחי וואטסאפ"))
    }

    @Test fun togglesAndBareSettingsOpenTheSetting() {
        assertEquals(VoiceCommand.Setting("wi fi"), VoiceCommands.parse("turn on Wi-Fi"))
        assertEquals(VoiceCommand.Setting("bluetooth"), VoiceCommands.parse("bluetooth settings"))
        assertEquals(VoiceCommand.Setting("בלוטוס"), VoiceCommands.parse("הפעל בלוטוס"))
        assertEquals(VoiceCommand.Setting("בלוטוס"), VoiceCommands.parse("הגדרות בלוטוס"))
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

    @Test fun messagesIsTheSmsAppNotNotificationSettings() {
        assertEquals(VoiceCommand.Open("הודעות"), VoiceCommands.parse("פתח הודעות"))
        val aliases =
            com.blink.launcher.core.prediction.search.AppVocabulary
                .aliases("com.google.android.apps.messaging")
        assertTrue(VoiceCommands.exact("הודעות", aliases) { it }.isNotEmpty())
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
