package com.blink.launcher.core.prediction.voice

import org.junit.Test
import kotlin.test.assertEquals

class VoiceMediaCommandsTest {
    private fun parse(text: String) = VoiceCommands.parse(text)

    @Test fun musicWithOrWithoutAnApp() {
        assertEquals(VoiceCommand.Play("Bohemian Rhapsody", null), parse("play Bohemian Rhapsody"))
        assertEquals(VoiceCommand.Play("Queen", MediaApp.Spotify), parse("play Queen on Spotify"))
        assertEquals(VoiceCommand.Play("עומר אדם", MediaApp.YouTube), parse("תנגן עומר אדם ביוטיוב"))
        assertEquals(VoiceCommand.Play(null, null), parse("תשמיע לי מוזיקה"))
        // "Play Store" said alone is the app, not a song.
        assertEquals(VoiceCommand.Unknown, parse("Play Store"))
    }

    @Test fun weatherHereOrInAPlace() {
        assertEquals(VoiceCommand.Weather(null), parse("what's the weather"))
        assertEquals(VoiceCommand.Weather(null), parse("מה מזג האוויר"))
        assertEquals(VoiceCommand.Weather("חיפה"), parse("מזג האוויר בחיפה"))
        assertEquals(VoiceCommand.Weather("London"), parse("weather in London"))
    }

    @Test fun navigationWithGluedHebrewAndApps() {
        assertEquals(VoiceCommand.Navigate("עזריאלי", NavigationApp.Waze), parse("נווט לעזריאלי בווייז"))
        assertEquals(VoiceCommand.Navigate("תל אביב", null), parse("תנווט ל תל אביב"))
        assertEquals(VoiceCommand.Navigate("the airport", NavigationApp.GoogleMaps), parse("navigate to the airport with Google Maps"))
    }

    @Test fun nearbyPlacesButExplicitSearchesStaySearches() {
        assertEquals(VoiceCommand.Nearby("pharmacy"), parse("find a pharmacy near me"))
        assertEquals(VoiceCommand.Nearby("מסעדות"), parse("מסעדות בסביבה"))
        assertEquals(VoiceCommand.Nearby("gas station"), parse("where is the nearest gas station"))
        assertEquals(VoiceCommand.Search("pizza near me"), parse("search for pizza near me"))
    }

    @Test fun volume() {
        assertEquals(VoiceCommand.Volume(VolumeChange.Up), parse("תגביר"))
        assertEquals(VoiceCommand.Volume(VolumeChange.Down), parse("turn down the volume"))
        assertEquals(VoiceCommand.Volume(VolumeChange.Mute), parse("השתק"))
        // Volume settings are still the settings page.
        assertEquals(VoiceCommand.Setting("volume"), parse("volume settings"))
    }

    @Test fun moreEverydayPhrasings() {
        assertEquals(VoiceCommand.Weather(null), parse("יירד גשם היום"))
        assertEquals(VoiceCommand.Navigate("Tel Aviv", NavigationApp.Waze), parse("take me to Tel Aviv with Waze"))
        // Without a maps app, "take me to" still opens an app by that name.
        assertEquals(VoiceCommand.Open("maps"), parse("take me to Maps"))
        assertEquals(VoiceCommand.Navigate("חיפה", null), parse("איך מגיעים לחיפה"))
        assertEquals(VoiceCommand.Play("Coldplay", null), parse("I want to listen to Coldplay"))
        assertEquals(VoiceCommand.Nearby("תחנת דלק"), parse("איפה תחנת דלק הכי קרובה"))
    }

    @Test fun phoneSuiteMisses() {
        assertEquals(VoiceCommand.Play("אייל גולן", MediaApp.YouTube), parse("תנגן את אייל גולן ביוטיוב"))
        assertEquals(VoiceCommand.Weather("London"), parse("what's the weather in London"))
    }
}
