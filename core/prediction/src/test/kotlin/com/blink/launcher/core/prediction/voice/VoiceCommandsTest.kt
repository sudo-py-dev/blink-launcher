package com.blink.launcher.core.prediction.voice

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class VoiceCommandsTest {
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
}
