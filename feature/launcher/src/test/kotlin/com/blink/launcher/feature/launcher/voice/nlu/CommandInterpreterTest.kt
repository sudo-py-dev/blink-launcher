package com.blink.launcher.feature.launcher.voice.nlu

import com.blink.launcher.core.model.Messenger
import com.blink.launcher.core.prediction.voice.VoiceCommand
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
}
