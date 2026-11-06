package com.blink.launcher.core.data.crash

import android.content.Context
import android.content.Intent
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * Replaces analytics: the last 5 crashes, stored in app-private files, exported only when the
 * user shares them from Settings.
 */
object CrashLog {
    private const val KEEP = 5

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { write(app, thread, error) }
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
        runCatching { write(context.applicationContext, Thread.currentThread(), error) }
    }

    fun entries(context: Context): List<File> = dir(context).listFiles()?.sortedByDescending { it.name }.orEmpty()

    /** A share-sheet intent with the crash reports as plain text; null when there are none. */
    fun shareIntent(context: Context): Intent? {
        val files = entries(context)
        if (files.isEmpty()) return null
        val text = files.joinToString("\n\n----\n\n") { it.readText() }
        val send =
            Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, "Blink crash log")
                .putExtra(Intent.EXTRA_TEXT, text)
        return Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private fun write(
        context: Context,
        thread: Thread,
        error: Throwable,
    ) {
        val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }
        val version =
            runCatching {
                context.packageManager
                    .getPackageInfo(
                        context.packageName,
                        0,
                    ).versionName
            }.getOrNull()
        val body =
            buildString {
                appendLine("time=${System.currentTimeMillis()} thread=${thread.name}")
                appendLine("app=$version android=${Build.VERSION.SDK_INT} device=${Build.MANUFACTURER} ${Build.MODEL}")
                append(trace)
            }
        val d = dir(context)
        File(d, "crash-${System.currentTimeMillis()}.txt").writeText(body)
        entries(context).drop(KEEP).forEach { it.delete() }
    }

    private fun dir(context: Context) = File(context.filesDir, "crashes").apply { mkdirs() }
}
