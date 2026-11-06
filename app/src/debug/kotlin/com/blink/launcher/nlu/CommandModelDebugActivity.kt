package com.blink.launcher.nlu

import android.app.Activity
import android.os.Bundle
import android.os.Debug
import android.text.method.ScrollingMovementMethod
import android.widget.TextView
import com.blink.launcher.R
import org.json.JSONObject
import java.util.concurrent.Executors

/** Explicit debug-only diagnostic entry point. Never reads contacts or executes commands. */
class CommandModelDebugActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val output =
            TextView(this).apply {
                setPadding(24, 24, 24, 24)
                textSize = 16f
                movementMethod = ScrollingMovementMethod()
                setText(R.string.nlu_diagnostics_loading)
            }
        setContentView(output)
        val command = intent.getStringExtra("command").orEmpty()
        val iterations = intent.getIntExtra("iterations", 1).coerceIn(1, 200)
        worker.execute {
            val start = System.nanoTime()
            val result =
                runCatching {
                    CommandModelDiagnostics(assets).use { engine ->
                        val loadMs = (System.nanoTime() - start) / 1e6
                        val times = ArrayList<Double>()
                        var sampledPssPeak = 0L
                        var prediction = JSONObject()
                        repeat(iterations) {
                            if (!Thread.currentThread().isInterrupted) {
                                prediction = engine.analyze(command)
                                if (prediction.has("inference_ms")) times += prediction.getDouble("inference_ms")
                                sampledPssPeak = maxOf(sampledPssPeak, Debug.getPss().toLong() * 1024)
                            }
                        }
                        times.sort()
                        prediction
                            .put("model_loading_ms", loadMs)
                            .put("iterations", iterations)
                            .put("sampled_process_pss_peak_bytes", sampledPssPeak)
                            .put("inference_p95_ms", if (times.isEmpty()) JSONObject.NULL else times[((times.size - 1) * .95).toInt()])
                            .put("ram_note", "Sampled whole-process PSS, not allocator peak or isolated inference RAM")
                    }
                }.getOrElse { error ->
                    JSONObject().put("execution_enabled", false).put("error", error.javaClass.simpleName).put("detail", error.message)
                }
            // One line in logcat too (tag BlinkNlu), so adb can read results without the screen.
            android.util.Log.i("BlinkNlu", result.toString())
            runOnUiThread { if (!isDestroyed) output.text = result.toString(2) }
        }
    }

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }
}
