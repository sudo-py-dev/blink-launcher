package com.blink.launcher.nlu

import android.content.res.AssetManager
import com.blink.launcher.feature.launcher.voice.nlu.CommandInterpreter
import com.blink.launcher.feature.launcher.voice.nlu.CommandModel
import org.json.JSONArray
import org.json.JSONObject

/** Debug view of the same model and decision rule the voice dialog uses. Executes nothing. */
internal class CommandModelDiagnostics(
    assets: AssetManager,
) : AutoCloseable {
    private val model = CommandModel(assets)

    fun analyze(text: String): JSONObject {
        val analysis = model.analyze(text)
        val decision = CommandInterpreter.decide(text, analysis, model.policy)
        val spans = JSONArray()
        analysis.spans.forEach {
            spans.put(
                JSONObject()
                    .put("label", it.kind)
                    .put("start", it.start)
                    .put("end", it.end)
                    .put("text", it.text),
            )
        }
        return JSONObject()
            .put("text", text)
            .put("raw_intent", analysis.intent)
            .put("model_accepted", analysis.accepted)
            .put("decided_by", decision.source.name)
            .put("command", decision.command.toString())
            .put("intent_confidence", analysis.intentConfidence)
            .put("quality_score", analysis.score)
            .put("supported_probability", analysis.support)
            .put("risks", JSONObject(analysis.risks))
            .put("spans", spans)
            .put("reason", analysis.reason ?: JSONObject.NULL)
            .put("offset_unit", "utf16")
            .put("inference_ms", analysis.inferenceMs)
            .put("execution_enabled", false)
    }

    override fun close() = model.close()
}
