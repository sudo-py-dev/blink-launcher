package com.blink.launcher.nlu

import android.content.res.AssetManager
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/** Bundled offline CPU inference for developer diagnostics. Has no action executors. */
internal class CommandModelDiagnostics(
    assets: AssetManager,
) : AutoCloseable {
    private val config = JSONObject(assets.open("command_nlu/config.json").bufferedReader().use { it.readText() })
    private val vocabulary = JSONObject(assets.open("command_nlu/vocabulary.json").bufferedReader().use { it.readText() })
    private val models: List<Interpreter>
    private val length = config.getInt("max_length")
    private val labels = config.getJSONArray("intents")
    private val kinds = listOf("app", "contact", "setting", "messenger", "phone", "query")

    init {
        check(Looper.myLooper() != Looper.getMainLooper()) { "Model loading must run off the UI thread" }
        val files = config.getJSONArray("models")
        var totalBytes = config.toString().toByteArray().size + vocabulary.toString().toByteArray().size
        val loaded = ArrayList<Interpreter>()
        try {
            repeat(files.length()) { index ->
                val filename = files.getString(index)
                require(filename.matches(Regex("[A-Za-z0-9_.-]+")) && !filename.contains(".."))
                val bytes = assets.open("command_nlu/$filename").use { it.readBytes() }
                totalBytes += bytes.size
                require(totalBytes <= 10_000_000) { "Model assets exceed the cap" }
                val buffer = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).put(bytes)
                buffer.rewind()
                loaded += Interpreter(buffer, Interpreter.Options().setNumThreads(2))
            }
            require(loaded.isNotEmpty())
            loaded.forEach { require(it.getInputTensor(0).shape().contentEquals(intArrayOf(1, length))) }
            models = loaded
        } catch (error: Exception) {
            loaded.forEach { it.close() }
            throw error
        }
    }

    data class Span(
        val kind: String,
        val start: Int,
        val end: Int,
        val confidence: Double,
        val gap: Double,
    )

    fun analyze(text: String): JSONObject {
        check(Looper.myLooper() != Looper.getMainLooper())
        val started = System.nanoTime()
        val tokens = CommandTokenizer.tokenize(text)
        if (tokens.isEmpty() || tokens.size + 1 > length) {
            return JSONObject()
                .put("text", text)
                .put("decision", "unknown")
                .put("reason", if (tokens.isEmpty()) "empty_input" else "sequence_overflow")
                .put("execution_enabled", false)
                .put("offset_unit", "utf16")
                .put("spans", JSONArray())
        }
        val input = ByteBuffer.allocateDirect(length * 4).order(ByteOrder.nativeOrder())
        input.putInt(2)
        tokens.forEach { input.putInt(vocabulary.optInt(it.value, 1)) }
        repeat(length - tokens.size - 1) { input.putInt(0) }
        input.rewind()
        val tokenized = System.nanoTime()
        val predictions =
            models.map { model ->
                val buffers =
                    (0 until model.outputTensorCount).associateWith { index ->
                        ByteBuffer.allocateDirect(model.getOutputTensor(index).numBytes()).order(ByteOrder.nativeOrder())
                    }
                input.rewind()
                model.runForMultipleInputsOutputs(arrayOf(input), buffers.mapValues { it.value as Any })
                buffers
                    .map { (index, buffer) ->
                        buffer.rewind()
                        model.getOutputTensor(index).shape().drop(1) to DoubleArray(buffer.capacity() / 4) { buffer.float.toDouble() }
                    }.toMap()
            }
        val inferred = System.nanoTime()

        fun average(shape: List<Int>): DoubleArray {
            val values = predictions.map { it.getValue(shape) }
            return DoubleArray(values.first().size) { i -> values.sumOf { it[i] } / values.size }
        }
        val probabilities = softmax(average(listOf(9)), config.getDouble("temperature"))
        val intentIndex = probabilities.indices.maxBy { probabilities[it] }
        val intent = labels.getString(intentIndex)
        val risks = average(listOf(5)).map(::sigmoid)
        val support = sigmoid(average(listOf(1))[0])
        val boundary = average(listOf(6, 2, length))
        val spans = ArrayList<Span>()
        val required =
            when (intent) {
                "open_app" -> listOf("app")
                "open_setting" -> listOf("setting")
                "call_contact", "message_contact" -> listOf("contact", "phone")
                "search_web" -> listOf("query")
                else -> emptyList()
            }
        var valid = true
        var certainty = 1.0
        if (required.isNotEmpty()) {
            val selected = required.mapNotNull { pointer(boundary, kinds.indexOf(it), tokens.size) }.maxByOrNull { it.gap }
            if (selected == null || selected.gap <= 0) {
                valid = false
            } else {
                spans += selected
                certainty = selected.confidence
                if (intent == "message_contact") {
                    val messenger = pointer(boundary, 3, tokens.size, selected)
                    if (messenger != null && messenger.gap > 0) {
                        spans += messenger
                        certainty = minOf(certainty, messenger.confidence)
                    }
                }
            }
        }
        val score = if (valid && intent != "unknown") probabilities[intentIndex] * support * (1 - risks.max()) * certainty else 0.0
        val accepted =
            intent != "unknown" && valid && score >= config.getDouble("quality_threshold") &&
                risks.max() < config.getDouble("risk_limit") && support >= config.getDouble("support_min")
        val entities = JSONArray()
        if (accepted) {
            spans.sortedBy { it.start }.forEach { span ->
                val start = tokens[span.start - 1].start
                val end = tokens[span.end - 1].end
                entities.put(
                    JSONObject()
                        .put("label", span.kind)
                        .put("start", start)
                        .put("end", end)
                        .put("text", text.substring(start, end)),
                )
            }
        }
        val result =
            JSONObject()
                .put("text", text)
                .put("raw_intent", intent)
                .put("decision", if (accepted) intent else "unknown")
                .put("would_accept", accepted)
                .put("execution_enabled", false)
                .put("deployment_approved", false)
                .put("intent_confidence", probabilities[intentIndex])
                .put("quality_score", score)
                .put("supported_probability", support)
                .put("risks", JSONArray(risks))
                .put("spans", entities)
                .put("offset_unit", "utf16")
                .put("tokenization_ms", (tokenized - started) / 1e6)
                .put("inference_ms", (inferred - tokenized) / 1e6)
                .put("decode_ms", (System.nanoTime() - inferred) / 1e6)
        return result
    }

    private fun pointer(
        values: DoubleArray,
        kind: Int,
        n: Int,
        exclude: Span? = null,
    ): Span? {
        val startLogits = values.copyOfRange(kind * 2 * length, (kind * 2 + 1) * length)
        val endLogits = values.copyOfRange((kind * 2 + 1) * length, (kind * 2 + 2) * length)
        var best = Double.NEGATIVE_INFINITY
        var begin = 0
        var end = 0
        for (a in 1..n) {
            for (b in a..n) {
                if (exclude != null && a <= exclude.end && b >= exclude.start) continue
                val score = startLogits[a] + endLogits[b]
                if (score > best) {
                    best = score
                    begin = a
                    end = b
                }
            }
        }
        if (begin == 0) return null
        val gap = best - startLogits[0] - endLogits[0]
        val confidence = sqrt(softmax(startLogits)[begin] * softmax(endLogits)[end])
        return Span(kinds[kind], begin, end, confidence, gap)
    }

    private fun sigmoid(value: Double) = 1 / (1 + exp(-value.coerceIn(-60.0, 60.0)))

    private fun softmax(
        values: DoubleArray,
        temperature: Double = 1.0,
    ): DoubleArray {
        val maximum = values.max() / temperature
        val result = values.map { exp(it / temperature - maximum) }
        val sum = result.sum()
        return result.map { it / sum }.toDoubleArray()
    }

    override fun close() {
        models.forEach { it.close() }
    }
}
