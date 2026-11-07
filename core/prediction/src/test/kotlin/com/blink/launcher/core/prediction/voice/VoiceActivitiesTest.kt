package com.blink.launcher.core.prediction.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceActivitiesTest {
    @Test fun selfie() {
        assertEquals(VoiceActivity.Selfie, VoiceActivities.match("תצלם סלפי"))
        assertEquals(VoiceActivity.Selfie, VoiceActivities.match("פתח מצלמה קדמית"))
        assertEquals(VoiceActivity.Selfie, VoiceActivities.match("take a selfie"))
    }

    @Test fun cameraAppStaysAnApp() {
        assertNull(VoiceActivities.match("open camera"))
        assertNull(VoiceActivities.match("פתח מצלמה"))
        assertNull(VoiceActivities.match("open YouTube"))
    }

    @Test fun videoAndPhoto() {
        assertEquals(VoiceActivity.Video, VoiceActivities.match("תצלם סרטון"))
        assertEquals(VoiceActivity.Video, VoiceActivities.match("record a video"))
        assertEquals(VoiceActivity.Photo, VoiceActivities.match("צלם תמונה"))
        assertEquals(VoiceActivity.Photo, VoiceActivities.match("take a picture"))
        assertNull(VoiceActivities.match("show my photos"))
    }

    @Test fun timer() {
        assertEquals(VoiceActivity.Timer(300), VoiceActivities.match("טיימר 5 דקות"))
        assertEquals(VoiceActivity.Timer(300), VoiceActivities.match("טיימר של חמש דקות"))
        assertEquals(VoiceActivity.Timer(90), VoiceActivities.match("set a timer for 1 minute 30 seconds"))
        assertEquals(VoiceActivity.Timer(1800), VoiceActivities.match("טיימר חצי שעה"))
        assertEquals(VoiceActivity.Timer(null), VoiceActivities.match("טיימר"))
    }

    @Test fun alarm() {
        assertEquals(VoiceActivity.Alarm(7, 30), VoiceActivities.match("שעון מעורר ל7:30"))
        assertEquals(VoiceActivity.Alarm(7, 0), VoiceActivities.match("wake me up at 7"))
        assertEquals(VoiceActivity.Alarm(19, 0), VoiceActivities.match("set an alarm for 7 pm"))
        assertEquals(VoiceActivity.Alarm(null, null), VoiceActivities.match("set an alarm"))
    }

    @Test fun spokenTimes() {
        // Time words as the model or MASSIVE-style speech gives them.
        assertEquals(VoiceActivity.Alarm(5, 0), VoiceActivities.alarm("בחמש בבוקר"))
        assertEquals(VoiceActivity.Alarm(17, 0), VoiceActivities.alarm("five p. m."))
        assertEquals(VoiceActivity.Alarm(7, 30), VoiceActivities.alarm("שבע וחצי"))
        assertEquals(VoiceActivity.Alarm(7, 30), VoiceActivities.alarm("seven thirty"))
        assertEquals(VoiceActivity.Alarm(23, 0), VoiceActivities.alarm("11 בלילה"))
        assertEquals(VoiceActivity.Alarm(2, 0), VoiceActivities.alarm("2 בלילה"))
        assertEquals(VoiceActivity.Alarm(12, 0), VoiceActivities.alarm("לשתים עשרה"))
        assertEquals(VoiceActivity.Alarm(12, 0), VoiceActivities.alarm("noon"))
        // Twelve at night is midnight, not noon.
        for (said in listOf("12 בלילה", "לשתים עשרה בלילה", "שתיים עשרה בלילה", "12 at night", "twelve at night", "12 am", "12 tonight")) {
            assertEquals(said, VoiceActivity.Alarm(0, 0), VoiceActivities.alarm(said))
        }
        assertEquals(VoiceActivity.Alarm(0, 30), VoiceActivities.alarm("12 וחצי בלילה"))
        assertEquals(VoiceActivity.Alarm(12, 0), VoiceActivities.alarm("12 בצהריים"))
        assertEquals(VoiceActivity.Alarm(12, 0), VoiceActivities.alarm("12 pm"))
        assertEquals(VoiceActivity.Alarm(inSeconds = 2400), VoiceActivities.alarm("ארבעים דקות מעכשיו"))
        assertEquals(VoiceActivity.Alarm(inSeconds = 7200), VoiceActivities.alarm("בעוד שעתיים"))
        assertEquals(VoiceActivity.Alarm(inSeconds = 600), VoiceActivities.alarm("set an alarm in 10 minutes"))
        assertEquals(VoiceActivity.Timer(7200), VoiceActivities.timer("שעתיים"))
        assertEquals(VoiceActivity.Timer(2700), VoiceActivities.timer("45 minutes"))
    }

    @Test fun flashlight() {
        assertEquals(VoiceActivity.Flashlight(true), VoiceActivities.match("תדליק פנס"))
        assertEquals(VoiceActivity.Flashlight(false), VoiceActivities.match("תכבה את הפנס"))
        assertEquals(VoiceActivity.Flashlight(false), VoiceActivities.match("turn off the flashlight"))
    }

    @Test fun negatedIsIgnored() {
        assertNull(VoiceActivities.match("don't take a selfie"))
        assertNull(VoiceActivities.match("אל תצלם סלפי"))
    }

    @Test fun answers() {
        assertEquals(VoiceAnswer.Yes, VoiceAnswers.parse("כן"))
        assertEquals(VoiceAnswer.Yes, VoiceAnswers.parse("כן בבקשה"))
        assertEquals(VoiceAnswer.Yes, VoiceAnswers.parse("Yes please"))
        assertEquals(VoiceAnswer.Yes, VoiceAnswers.parse("יאללה"))
        assertEquals(VoiceAnswer.No, VoiceAnswers.parse("לא"))
        assertEquals(VoiceAnswer.No, VoiceAnswers.parse("לא תודה"))
        assertEquals(VoiceAnswer.No, VoiceAnswers.parse("yes no wait"))
        assertEquals(VoiceAnswer.Unclear, VoiceAnswers.parse("what is the weather"))
    }
}
