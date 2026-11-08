package com.blink.launcher.feature.launcher.voice.nlu

import android.content.res.AssetManager
import android.os.Looper
import org.json.JSONObject
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.sqrt

/** A decoded entity, with UTF-16 offsets into the original text. */
data class ModelSpan(
    val kind: String,
    val start: Int,
    val end: Int,
    val text: String,
)

/** One model reading of a command. [accepted] applies the bundled beta policy. */
data class ModelAnalysis(
    val intent: String,
    val accepted: Boolean,
    val score: Double,
    val intentConfidence: Double,
    val support: Double,
    val risks: Map<String, Double>,
    val spans: List<ModelSpan>,
    /** Why the model could not even propose a command, e.g. "sequence_overflow". */
    val reason: String? = null,
    val inferenceMs: Double = 0.0,
) {
    val maxRisk: Double get() = risks.values.maxOrNull() ?: 0.0

    fun span(vararg kinds: String): ModelSpan? = spans.firstOrNull { it.kind in kinds }
}

/** The thresholds the app acts on (bundle config.json); see tools/command_nlu/calibrate.py. */
data class CommandPolicy(
    val temperature: Double,
    val qualityThreshold: Double,
    val riskLimit: Double,
    val supportMin: Double,
    val riskVeto: Boolean,
    /** Only these risks block the parser; "ambiguous"/"unsupported" misfire on short commands. */
    val vetoRisks: Set<String> = setOf("negation", "cancellation", "multi_action"),
    val parserFallback: Boolean,
)

/**
 * Offline CPU inference with the bundled command model (assets/command_nlu). Not thread-safe:
 * callers serialize [analyze]. Must be created and used off the main thread.
 */
class CommandModel(
    assets: AssetManager,
) : AutoCloseable {
    private val config = JSONObject(assets.open("$DIR/config.json").bufferedReader().use { it.readText() })
    private val vocabulary = JSONObject(assets.open("$DIR/vocabulary.json").bufferedReader().use { it.readText() })
    private val length = config.getInt("max_length")
    private val maxInput = config.optInt("max_input_utf16", 4096)
    private val labels = config.getJSONArray("intents").let { a -> List(a.length()) { a.getString(it) } }
    private val kinds = config.getJSONArray("entity_kinds").let { a -> List(a.length()) { a.getString(it) } }
    private val riskLabels = config.getJSONArray("risk_labels").let { a -> List(a.length()) { a.getString(it) } }
    val policy: CommandPolicy
    private val interpreter: Interpreter

    /** v4 models take a second input of hashed character n-grams per token; v3 models do not. */
    private var tokenInput = 0
    private var gramInput = -1
    private var gramsPerToken = 0

    init {
        check(Looper.myLooper() != Looper.getMainLooper()) { "Model loading must run off the UI thread" }
        val beta = config.getJSONObject("beta_policy")
        policy =
            CommandPolicy(
                temperature = beta.getDouble("temperature"),
                qualityThreshold = beta.getDouble("quality_threshold"),
                riskLimit = beta.getDouble("risk_limit"),
                supportMin = beta.getDouble("support_min"),
                riskVeto = beta.optBoolean("risk_veto", true),
                vetoRisks =
                    beta.optJSONArray("veto_risks")?.let { a -> List(a.length()) { a.getString(it) }.toSet() }
                        ?: setOf("negation", "cancellation", "multi_action"),
                parserFallback = beta.optBoolean("parser_fallback", true),
            )
        val filename = beta.getString("model")
        require(filename.matches(Regex("[A-Za-z0-9_.-]+")) && ".." !in filename)
        val bytes = assets.open("$DIR/$filename").use { it.readBytes() }
        require(bytes.size <= MAX_MODEL_BYTES) { "Model asset exceeds the cap" }
        val buffer = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).put(bytes)
        buffer.rewind()
        interpreter = Interpreter(buffer, Interpreter.Options().setNumThreads(2))
        try {
            for (i in 0 until interpreter.inputTensorCount) {
                val shape = interpreter.getInputTensor(i).shape()
                when (shape.size) {
                    2 -> {
                        require(shape.contentEquals(intArrayOf(1, length)))
                        tokenInput = i
                    }

                    3 -> {
                        require(shape[1] == length)
                        gramInput = i
                        gramsPerToken = shape[2]
                    }

                    else -> {
                        error("Unexpected model input $i")
                    }
                }
            }
        } catch (error: Exception) {
            interpreter.close()
            throw error
        }
    }

    private class Pointer(
        val kind: Int,
        val begin: Int,
        val end: Int,
        val confidence: Double,
        val gap: Double,
    )

    fun analyze(text: String): ModelAnalysis {
        check(Looper.myLooper() != Looper.getMainLooper())
        val tokens = if (text.length > maxInput) emptyList() else CommandTokenizer.tokenize(text)
        if (tokens.isEmpty() || tokens.size + 1 > length) {
            val reason = if (text.isBlank()) "empty_input" else "sequence_overflow"
            return ModelAnalysis("unknown", false, 0.0, 0.0, 0.0, emptyMap(), emptyList(), reason)
        }
        val input = ByteBuffer.allocateDirect(length * 4).order(ByteOrder.nativeOrder())
        input.putInt(CLS_ID)
        tokens.forEach { input.putInt(vocabulary.optInt(it.value, UNKNOWN_ID)) }
        repeat(length - tokens.size - 1) { input.putInt(PAD_ID) }
        input.rewind()
        val inputs = arrayOfNulls<Any>(interpreter.inputTensorCount)
        inputs[tokenInput] = input
        if (gramInput >= 0) {
            // Position 0 is the CLS slot and padding stays 0, exactly as in training.
            val grams = ByteBuffer.allocateDirect(length * gramsPerToken * 4).order(ByteOrder.nativeOrder())
            repeat(gramsPerToken) { grams.putInt(0) }
            tokens.forEach { token ->
                val ids = CommandTokenizer.grams(token.value)
                repeat(gramsPerToken) { grams.putInt(ids.getOrElse(it) { 0 }) }
            }
            repeat((length - tokens.size - 1) * gramsPerToken) { grams.putInt(0) }
            grams.rewind()
            inputs[gramInput] = grams
        }
        val started = System.nanoTime()
        val buffers =
            (0 until interpreter.outputTensorCount).associateWith { index ->
                ByteBuffer.allocateDirect(interpreter.getOutputTensor(index).numBytes()).order(ByteOrder.nativeOrder())
            }
        interpreter.runForMultipleInputsOutputs(inputs, buffers.mapValues { it.value as Any })
        val outputs =
            buffers
                .map { (index, buffer) ->
                    buffer.rewind()
                    interpreter.getOutputTensor(index).shape().drop(1) to DoubleArray(buffer.capacity() / 4) { buffer.float.toDouble() }
                }.toMap()
        val inferenceMs = (System.nanoTime() - started) / 1e6

        val probabilities = softmax(outputs.getValue(listOf(labels.size)), policy.temperature)
        val intentIndex = probabilities.indices.maxBy { probabilities[it] }
        val intent = labels[intentIndex]
        val risks = outputs.getValue(listOf(riskLabels.size)).map(::sigmoid)
        val support = sigmoid(outputs.getValue(listOf(1))[0])
        val boundary = outputs.getValue(listOf(kinds.size, 2, length))

        val chosen = ArrayList<Pointer>()
        var valid = true
        var certainty = 1.0
        val required = REQUIRED[intent].orEmpty()
        if (required.isNotEmpty()) {
            val selected = required.mapNotNull { pointer(boundary, kinds.indexOf(it), tokens.size) }.maxByOrNull { it.gap }
            if (selected == null || selected.gap <= 0) {
                valid = false
            } else {
                chosen += selected
                certainty = selected.confidence
                if (intent == "message_contact") {
                    val messenger = pointer(boundary, kinds.indexOf("messenger"), tokens.size, selected)
                    if (messenger != null && messenger.gap > 0) {
                        chosen += messenger
                        certainty = minOf(certainty, messenger.confidence)
                    }
                }
            }
        }
        // Optional details: "set an alarm" is fine without a time, but use one when it is there.
        OPTIONAL[intent].orEmpty().forEach { kind ->
            val index = kinds.indexOf(kind)
            if (index >= 0) pointer(boundary, index, tokens.size)?.takeIf { it.gap > 0 }?.let { chosen += it }
        }
        val maxRisk = risks.max()
        val proposes = valid && intent != "unknown"
        val score = if (proposes) probabilities[intentIndex] * support * (1 - maxRisk) * certainty else 0.0
        val accepted =
            proposes && score >= policy.qualityThreshold && maxRisk < policy.riskLimit && support >= policy.supportMin
        val spans =
            chosen.sortedBy { it.begin }.map { p ->
                var start = tokens[p.begin - 1].start
                val end = tokens[p.end - 1].end
                // The tokenizer drops "+", but "+972 …" must keep it to stay an international number.
                if (kinds[p.kind] == "phone" && start > 0 && text[start - 1] == '+') start--
                ModelSpan(kinds[p.kind], start, end, text.substring(start, end))
            }
        return ModelAnalysis(
            intent = intent,
            accepted = accepted,
            score = score,
            intentConfidence = probabilities[intentIndex],
            support = support,
            risks = riskLabels.zip(risks).toMap(),
            spans = spans,
            reason = if (!valid) "missing_entity" else null,
            inferenceMs = inferenceMs,
        )
    }

    /** Best span for entity [kind]; [exclude] keeps the messenger out of the contact span. */
    private fun pointer(
        values: DoubleArray,
        kind: Int,
        n: Int,
        exclude: Pointer? = null,
    ): Pointer? {
        val startLogits = values.copyOfRange(kind * 2 * length, (kind * 2 + 1) * length)
        val endLogits = values.copyOfRange((kind * 2 + 1) * length, (kind * 2 + 2) * length)
        var best = Double.NEGATIVE_INFINITY
        var begin = 0
        var end = 0
        for (a in 1..n) {
            for (b in a..n) {
                if (exclude != null && a <= exclude.end && b >= exclude.begin) continue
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
        return Pointer(kind, begin, end, confidence, gap)
    }

    override fun close() {
        interpreter.close()
    }

    private companion object {
        const val DIR = "command_nlu"
        const val PAD_ID = 0
        const val UNKNOWN_ID = 1
        const val CLS_ID = 2
        const val MAX_MODEL_BYTES = 10_000_000
        val REQUIRED =
            mapOf(
                "open_app" to listOf("app"),
                "open_setting" to listOf("setting"),
                "call_contact" to listOf("contact", "phone"),
                "message_contact" to listOf("contact", "phone"),
                "search_web" to listOf("query"),
                "navigate" to listOf("query"),
                "find_nearby" to listOf("query"),
            )
        val OPTIONAL =
            mapOf(
                "set_alarm" to listOf("time"),
                "set_timer" to listOf("duration"),
                "play_media" to listOf("query", "app"),
                "weather" to listOf("query"),
                "navigate" to listOf("app"),
            )

        fun sigmoid(value: Double) = 1 / (1 + exp(-value.coerceIn(-60.0, 60.0)))

        fun softmax(
            values: DoubleArray,
            temperature: Double = 1.0,
        ): DoubleArray {
            val maximum = values.max() / temperature
            val result = values.map { exp(it / temperature - maximum) }
            val sum = result.sum()
            return result.map { it / sum }.toDoubleArray()
        }
    }
}
