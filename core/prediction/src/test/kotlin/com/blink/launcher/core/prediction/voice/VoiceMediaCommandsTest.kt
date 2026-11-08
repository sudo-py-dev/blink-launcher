package com.blink.launcher.core.prediction.voice

import org.junit.Test
import kotlin.test.assertEquals

class VoiceMediaCommandsTest {
    @Test fun modelEntitiesResolveTheirApps() {
        assertEquals("Queen" to MediaApp.Spotify, VoiceMediaCommands.splitMediaApp("Queen on Spotify"))
        assertEquals("אייל גולן" to MediaApp.YouTube, VoiceMediaCommands.splitMediaApp("את אייל גולן ביוטיוב"))
        assertEquals("עזריאלי" to NavigationApp.Waze, VoiceMediaCommands.splitNavigationApp("עזריאלי בווייז"))
        assertEquals("the airport" to NavigationApp.GoogleMaps, VoiceMediaCommands.splitNavigationApp("the airport with Google Maps"))
    }
}
