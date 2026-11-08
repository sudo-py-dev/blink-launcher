package com.blink.launcher.feature.launcher.voice.nlu

import com.blink.launcher.core.model.Messenger
import com.blink.launcher.core.prediction.voice.MediaApp
import com.blink.launcher.core.prediction.voice.NavigationApp
import com.blink.launcher.core.prediction.voice.VoiceActivity
import com.blink.launcher.core.prediction.voice.VoiceCommand
import com.blink.launcher.core.prediction.voice.VoiceQuestion
import com.blink.launcher.core.prediction.voice.VolumeChange
import org.junit.Assert.assertEquals
import org.junit.Test

class CommandInterpreterTest {
    private val policy = CommandPolicy(1.5, .6, .5, .5, riskVeto = true, parserFallback = true)

    private fun analysis(
        intent: String,
        accepted: Boolean = true,
        risk: Double = 0.0,
        vararg spans: ModelSpan,
    ) = ModelAnalysis(intent, accepted, if (accepted) .9 else .1, .9, .9, mapOf("negation" to risk), spans.toList())

    @Test fun plainSettingsOpenThePhoneSettings() {
        for (text in listOf("פתח הגדרות", "הגדרות הטלפון", "open settings", "היי בלינק תפתח הגדרות")) {
            assertEquals(
                text,
                VoiceCommand.DeviceSettings,
                CommandInterpreter.decide(text, analysis("open_launcher_settings"), policy).command,
            )
        }
        assertEquals(
            VoiceCommand.DeviceSettings,
            CommandInterpreter.decide("phone settings", analysis("open_device_settings"), policy).command,
        )
        val generic = analysis("open_setting", spans = arrayOf(ModelSpan("setting", 5, 10, "phone")))
        assertEquals(VoiceCommand.DeviceSettings, CommandInterpreter.decide("open phone settings", generic, policy).command)
    }

    @Test fun alarmKeepsTheWordsAfterTheMarkedTime() {
        val text = "תכוון שעון מעורר ל12 בלילה"
        val start = text.indexOf("12")
        val night = analysis("set_alarm", spans = arrayOf(ModelSpan("time", start, start + 2, "12")))
        assertEquals(VoiceCommand.Activity(VoiceActivity.Alarm(0, 0)), CommandInterpreter.decide(text, night, policy).command)
        val english = "set an alarm for 11 at night"
        val at = english.indexOf("11")
        val eleven = analysis("set_alarm", spans = arrayOf(ModelSpan("time", at, at + 2, "11")))
        assertEquals(VoiceCommand.Activity(VoiceActivity.Alarm(23, 0)), CommandInterpreter.decide(english, eleven, policy).command)
    }

    @Test fun mediaMapsAndVolumeIntents() {
        fun decide(
            intent: String,
            vararg spans: ModelSpan,
        ) = CommandInterpreter.decide("anything", analysis(intent, spans = spans), policy).command
        assertEquals(
            VoiceCommand.Play("Queen", MediaApp.Spotify),
            decide("play_media", ModelSpan("query", 5, 10, "Queen"), ModelSpan("app", 14, 21, "Spotify")),
        )
        assertEquals(VoiceCommand.Play(null, null), decide("play_media"))
        assertEquals(VoiceCommand.Play(null, null), decide("play_media", ModelSpan("query", 10, 16, "מוזיקה")))
        // An app span that is the song itself is ignored; one glued into the query is split off.
        assertEquals(
            VoiceCommand.Play("Queen", null),
            decide("play_media", ModelSpan("query", 5, 10, "Queen"), ModelSpan("app", 5, 10, "Queen")),
        )
        assertEquals(
            VoiceCommand.Navigate("עזריאלי", NavigationApp.Waze),
            decide("navigate", ModelSpan("query", 5, 18, "עזריאלי בווייז")),
        )
        assertEquals(VoiceCommand.Weather(null), decide("weather"))
        assertEquals(VoiceCommand.Nearby("pharmacy"), decide("find_nearby", ModelSpan("query", 5, 13, "pharmacy")))
        assertEquals(VoiceCommand.Volume(VolumeChange.Mute), decide("volume_mute"))
    }

    @Test fun questionIntentsAreAnswered() {
        mapOf(
            "ask_time" to VoiceQuestion.Time,
            "ask_date" to VoiceQuestion.Date,
            "ask_battery" to VoiceQuestion.Battery,
            "ask_alarm" to VoiceQuestion.Alarm,
        ).forEach { (intent, question) ->
            assertEquals(intent, VoiceCommand.Question(question), CommandInterpreter.decide("anything", analysis(intent), policy).command)
        }
        // The model abstains: the parser still answers a plain question.
        assertEquals(
            VoiceCommand.Question(VoiceQuestion.Time),
            CommandInterpreter.decide("מה השעה", analysis("unknown", accepted = false), policy).command,
        )
    }

    @Test fun blinkSettingsNeedBlinkInTheWords() {
        for (text in listOf("הגדרות בלינק", "Blink settings", "open launcher settings", "תפתח את ההגדרות של המשגר")) {
            assertEquals(
                text,
                VoiceCommand.LauncherSettings,
                CommandInterpreter.decide(text, analysis("open_launcher_settings"), policy).command,
            )
        }
    }

    @Test fun parserOpensPhoneSettingsWhenTheModelAbstains() {
        for (text in listOf("הגדרות הטלפון", "תפתח את ההגדרות", "go to settings", "device settings")) {
            assertEquals(
                text,
                VoiceCommand.DeviceSettings,
                CommandInterpreter.decide(text, analysis("unknown", accepted = false), policy).command,
            )
        }
    }

    @Test fun aRequestThatTakesItselfBackNeverActs() {
        for (text in listOf(
            "תראה את ההגדרות של בלינק, שכח מזה",
            "תסביר לי מה אפשר להגיד לך, שכח מזה",
            "תתקשר לאמא בעצם לא",
            "open WhatsApp, never mind",
            "call mom scratch that",
            "no need to are there any hairdresser near me",
            "אין צורך לחפש מסעדות",
            "I don't want you to call mom",
            "给妈妈打电话，算了",
        )) {
            assertEquals(text, CommandSource.Rejected, CommandInterpreter.decide(text, analysis("help"), policy).source)
        }
        // A command that only contains such words still acts.
        assertEquals(VoiceCommand.Help, CommandInterpreter.decide("עזרה", analysis("help"), policy).command)
        assertEquals(CommandSource.Model, CommandInterpreter.decide("open never mind app", analysis("help"), policy).source)
    }

    @Test fun leadingNegationNeverActs() {
        for (text in listOf(
            "אל תתקשר לאמא",
            "היי בלינק אל תדליק פנס",
            "don't call mom",
            "please never open Waze",
            "не звони маме",
            "不要打电话给妈妈",
        )) {
            val result = CommandInterpreter.decide(text, analysis("call_contact", spans = arrayOf(ModelSpan("contact", 0, 1, "x"))), policy)
            assertEquals(text, CommandSource.Rejected, result.source)
            assertEquals(text, VoiceCommand.Unknown, result.command)
        }
        // A negation word later in the sentence is not a leading negation.
        assertEquals(false, CommandInterpreter.leadsWithNegation("תתקשר לאלון"))
        assertEquals(false, CommandInterpreter.leadsWithNegation("search do not disturb mode"))
    }

    @Test fun acceptedModelDecides() {
        val text = "could I make a phone call to Tali Hillcrest"
        val result =
            CommandInterpreter.decide(
                text,
                analysis("call_contact", spans = arrayOf(ModelSpan("contact", 29, 43, "Tali Hillcrest"))),
                policy,
            )
        assertEquals(CommandSource.Model, result.source)
        assertEquals(VoiceCommand.Call("Tali Hillcrest"), result.command)
    }

    @Test fun messengerSpanMapsToMessenger() {
        val result =
            CommandInterpreter.decide(
                "message Dana on WhatsApp",
                analysis(
                    "message_contact",
                    spans = arrayOf(ModelSpan("contact", 8, 12, "Dana"), ModelSpan("messenger", 16, 24, "WhatsApp")),
                ),
                policy,
            )
        assertEquals(VoiceCommand.Message("Dana", Messenger.WhatsApp), result.command)
    }

    @Test fun rejectedModelFallsBackToParser() {
        val result = CommandInterpreter.decide("open camera", analysis("open_app", accepted = false), policy)
        assertEquals(CommandSource.Parser, result.source)
        assertEquals(VoiceCommand.Open("camera"), result.command)
    }

    @Test fun riskVetoBlocksParserActions() {
        val result = CommandInterpreter.decide("call her instead", analysis("call_contact", accepted = false, risk = .9), policy)
        assertEquals(CommandSource.Rejected, result.source)
        assertEquals(VoiceCommand.Unknown, result.command)
    }

    @Test fun ambiguousRiskDoesNotBlockParser() {
        // On the phone, "Call Mom" scored ambiguous=0.99; it must still reach the parser.
        val analysis = ModelAnalysis("unknown", false, 0.0, .9, 0.0, mapOf("ambiguous" to .99, "unsupported" to .9), emptyList())
        val result = CommandInterpreter.decide("Call Mom", analysis, policy)
        assertEquals(CommandSource.Parser, result.source)
        assertEquals(VoiceCommand.Call("mom"), result.command)
    }

    @Test fun riskVetoStillAllowsCancel() {
        val result = CommandInterpreter.decide("cancel", analysis("home", accepted = false, risk = .9), policy)
        assertEquals(VoiceCommand.Home, result.command)
    }

    @Test fun missingModelUsesParser() {
        val result = CommandInterpreter.decide("call Mom", null, null)
        assertEquals(CommandSource.Parser, result.source)
        assertEquals(VoiceCommand.Call("mom"), result.command)
    }

    @Test fun modelAlarmUsesItsTimeSpan() {
        val text = "תעיר אותי בשבע וחצי"
        val result =
            CommandInterpreter.decide(text, analysis("set_alarm", spans = arrayOf(ModelSpan("time", 10, 19, "שבע וחצי"))), policy)
        assertEquals(CommandSource.Model, result.source)
        assertEquals(VoiceCommand.Activity(VoiceActivity.Alarm(7, 30)), result.command)
    }

    @Test fun modelTimerWithoutLengthOpensTimer() {
        val result = CommandInterpreter.decide("טיימר חדש", analysis("set_timer"), policy)
        assertEquals(VoiceCommand.Activity(VoiceActivity.Timer(null)), result.command)
    }

    @Test fun activityWordsBackUpTheModel() {
        val result = CommandInterpreter.decide("תצלם סלפי", analysis("unknown", accepted = false), policy)
        assertEquals(VoiceCommand.Activity(VoiceActivity.Selfie), result.command)
    }

    @Test fun messengerInsideNameIsSplitOff() {
        // Seen on a phone: the contact span came back as "אבא בוואטסאפ".
        assertEquals(VoiceCommand.Message("אבא", Messenger.WhatsApp), CommandInterpreter.splitMessenger("אבא בוואטסאפ"))
        assertEquals(VoiceCommand.Message("Dana", Messenger.Telegram), CommandInterpreter.splitMessenger("Dana on Telegram"))
        assertEquals(VoiceCommand.Message("Dana", Messenger.WhatsAppBusiness), CommandInterpreter.splitMessenger("Dana WhatsApp Business"))
        assertEquals(VoiceCommand.Message("דני כהן"), CommandInterpreter.splitMessenger("דני כהן"))
    }
}
