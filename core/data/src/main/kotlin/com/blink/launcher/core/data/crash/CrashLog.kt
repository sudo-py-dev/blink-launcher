package com.blink.launcher.core.data.crash

import android.content.Context
import android.content.Intent
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * Replaces analytics: the last [KEEP] bug reports (crashes and errors Blink survived), stored in
 * app-private files and exported only when the user shares them. Each report carries the device
 * facts from [DeviceInfo]; nothing that identifies the user.
 */
object CrashLog {
    private const val KEEP = 10
    private const val MAGIC = "blink-report v2"
    private const val MAX_MESSAGE = 500
    private val ID = Regex("crash-\\d+\\.txt")

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { write(app, CrashReport.Kind.Crash, thread, error) }
            previous?.uncaughtException(thread, error)
        }
    }

    /**
     * An error Blink survived (a failed background refresh), kept in the same local log so it can
     * still be shared and fixed. The home screen keeps running.
     */
    fun recordHandled(
        context: Context,
        error: Throwable,
    ) {
        runCatching { write(context.applicationContext, CrashReport.Kind.Handled, Thread.currentThread(), error) }
    }

    fun entries(context: Context): List<File> =
        dir(context)
            .listFiles { f -> f.name.endsWith(".txt") }
            ?.sortedByDescending { it.name }
            .orEmpty()

    /** Every stored report, newest first. Unreadable files are skipped. */
    fun reports(context: Context): List<CrashReport> = entries(context).mapNotNull { runCatching { parse(it) }.getOrNull() }

    fun delete(
        context: Context,
        id: String,
    ) {
        if (ID.matches(id)) File(dir(context), id).delete()
    }

    fun clear(context: Context) {
        entries(context).forEach { it.delete() }
    }

    /** A share-sheet intent with [reports] as plain text (all stored reports when null); null when there are none. */
    fun shareIntent(
        context: Context,
        reports: List<CrashReport>? = null,
    ): Intent? {
        val list = reports ?: reports(context)
        if (list.isEmpty()) return null
        val subject = if (list.size == 1) "Blink bug report: ${list.single().errorName}" else "Blink bug reports (${list.size})"
        val send =
            Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, subject)
                .putExtra(Intent.EXTRA_TEXT, list.joinToString("\n\n----\n\n") { it.raw })
        return Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private fun write(
        context: Context,
        kind: CrashReport.Kind,
        thread: Thread,
        error: Throwable,
    ) {
        val time = System.currentTimeMillis()
        val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
        val root = generateSequence(error) { it.cause?.takeIf { c -> c !== it } }.last()
        val body =
            buildString {
                appendLine(MAGIC)
                appendLine("kind: ${kind.name.lowercase()}")
                appendLine("time: $time")
                appendLine("thread: ${thread.name}")
                appendLine("error: ${error.javaClass.name}")
                appendLine("message: ${oneLine(error.message)}")
                if (root !== error) appendLine("root cause: ${root.javaClass.name}: ${oneLine(root.message)}")
                DeviceInfo.collect(context).forEach { (key, value) -> appendLine("$key: ${oneLine(value)}") }
                appendLine()
                append(trace)
            }
        File(dir(context), "crash-$time.txt").writeText(body)
        entries(context).drop(KEEP).forEach { it.delete() }
    }

    private fun oneLine(text: String?): String =
        text
            .orEmpty()
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(MAX_MESSAGE)

    /** Reads both this format and the v1 one (`time=… thread=…` then `app=… android=… device=…`). */
    internal fun parse(file: File): CrashReport {
        val raw = file.readText()
        val fileTime =
            file.name
                .removePrefix("crash-")
                .removeSuffix(".txt")
                .toLongOrNull() ?: file.lastModified()
        if (!raw.startsWith(MAGIC)) return parseV1(file.name, raw, fileTime)
        val header = raw.substringBefore("\n\n").lines().drop(1)
        val trace = raw.substringAfter("\n\n", "")
        val fields = header.mapNotNull { line -> line.split(": ", limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }
        val map = fields.toMap()
        return CrashReport(
            id = file.name,
            time = map["time"]?.toLongOrNull() ?: fileTime,
            kind = if (map["kind"] == "handled") CrashReport.Kind.Handled else CrashReport.Kind.Crash,
            thread = map["thread"].orEmpty(),
            error = map["error"].orEmpty(),
            message = map["message"].orEmpty(),
            rootCause = map["root cause"],
            device = fields.filter { it.first !in REPORT_KEYS },
            trace = trace,
            raw = raw,
        )
    }

    private fun parseV1(
        id: String,
        raw: String,
        fileTime: Long,
    ): CrashReport {
        val lines = raw.lines()
        val pairs =
            lines.take(2).flatMap {
                Regex("(\\w+)=(.*?)(?=\\s+\\w+=|$)").findAll(it).map { m ->
                    m.groupValues[1] to m.groupValues[2]
                }
            }
        val map = pairs.toMap()
        val trace = lines.drop(2).joinToString("\n")
        val first = trace.lineSequence().firstOrNull().orEmpty()
        return CrashReport(
            id = id,
            time = map["time"]?.toLongOrNull() ?: fileTime,
            kind = CrashReport.Kind.Crash,
            thread = map["thread"].orEmpty(),
            error = first.substringBefore(": "),
            message = first.substringAfter(": ", ""),
            rootCause = null,
            device = pairs.filter { it.first in setOf("app", "android", "device") },
            trace = trace,
            raw = raw,
        )
    }

    private val REPORT_KEYS = setOf("kind", "time", "thread", "error", "message", "root cause")

    private fun dir(context: Context) = File(context.filesDir, "crashes").apply { mkdirs() }
}

/** One stored bug report, parsed for display. [raw] is exactly what sharing sends. */
data class CrashReport(
    val id: String,
    val time: Long,
    val kind: Kind,
    val thread: String,
    val error: String,
    val message: String,
    val rootCause: String?,
    val device: List<Pair<String, String>>,
    val trace: String,
    val raw: String,
) {
    enum class Kind { Crash, Handled }

    /** `IllegalStateException` rather than `java.lang.IllegalStateException`. */
    val errorName: String get() = error.substringAfterLast('.').ifEmpty { "Error" }
}
