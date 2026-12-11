package com.blink.launcher.core.model

import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Release gate for a class of crash emulators rarely show: calls into Android system services
 * fail at random on real phones (Binder buffer overflow, service restarts, a profile going away,
 * a missing activity). Every such call in Blink's own code must sit inside `systemCall`,
 * `runCatching` or `try`, or carry `// system-call-ok: <reason>` on its line.
 * A new unguarded call fails this test, so it is caught before it ships.
 */
class SystemCallGuardTest {
    /** APIs that cross into another process (or start one) and can throw at any time. */
    private val risky =
        listOf(
            "getInstalledProvidersForProfile(",
            "getActivityList(",
            "getShortcuts(",
            "getShortcutIconDrawable(",
            "queryEvents(",
            "queryAndAggregateUsageStats(",
            "getAppWidgetInfo(",
            "allocateAppWidgetId(",
            "deleteAppWidgetId(",
            "startAppWidgetConfigureActivityForResult(",
            "bindAppWidgetIdIfAllowed(",
            "updateAppWidgetSize(",
            "getUserForSerialNumber(",
            "getSerialNumberForUser(",
            "isQuietModeEnabled(",
            "requestQuietModeEnabled(",
            "getLauncherUserInfo(",
            "startMainActivity(",
            "startAppDetailsActivity(",
            "startShortcut(",
            "pinShortcuts(",
            "contentResolver.query(",
            "openInputStream(",
            "getDevices(",
            "startActivity(",
            "launcherApps.profiles",
        )

    private val guards = listOf("systemCall", "runCatching", "recoverCatching", "try")

    private fun root(): File {
        var dir: File? = File("").absoluteFile
        while (dir != null && !File(dir, "settings.gradle.kts").exists()) dir = dir.parentFile
        return dir ?: error("repository root not found")
    }

    private fun sources(): List<File> =
        listOf("app", "core/data", "feature/launcher")
            .map { File(root(), "$it/src/main/kotlin") }
            .flatMap { it.walkTopDown().filter { f -> f.extension == "kt" }.toList() }

    /** True when some block around [offset] was opened by a guard (`systemCall {`, `try {` …). */
    private fun guarded(
        text: String,
        offset: Int,
    ): Boolean {
        var depth = 0
        var i = offset
        while (i > 0) {
            i--
            when (text[i]) {
                '}' -> {
                    depth++
                }

                '{' -> {
                    if (depth == 0) {
                        // An enclosing block: look at what opened it, on its own line.
                        val lineStart = text.lastIndexOf('\n', i) + 1
                        val opener = text.substring(lineStart, i)
                        if (guards.any { g -> Regex("\\b$g\\b").containsMatchIn(opener) }) return true
                    } else {
                        depth--
                    }
                }
            }
        }
        return false
    }

    @Test fun recognizesRecoveryAndNestedGuards() {
        for (guard in guards) {
            val code = "$guard { items.map { service.getActivityList() } }"
            assertTrue(guarded(code, code.indexOf("getActivityList")), guard)
        }
    }

    @Test fun rejectsCallsAfterClosedGuards() {
        val code = "runCatching { service.safe() }; service.getActivityList()"
        assertFalse(guarded(code, code.indexOf("getActivityList")))
        assertFalse(guarded("service.getActivityList()", 8))
    }

    @Test fun everyRiskySystemCallIsGuarded() {
        val files = sources()
        assertTrue(files.size > 20, "expected to scan Blink's sources, found ${files.size} files")
        val problems = ArrayList<String>()
        for (file in files) {
            val text = file.readText()
            val lines = text.lines()
            var offset = 0
            lines.forEachIndexed { n, line ->
                val code = line.substringBefore("//")
                for (api in risky) {
                    val at = code.indexOf(api)
                    if (at < 0 || line.contains("system-call-ok:")) continue
                    // Declarations and the guard helper itself are not calls.
                    if (Regex("\\bfun\\s+\\w*$").containsMatchIn(code.substring(0, at))) {
                        continue
                    }
                    if (!guarded(text, offset + at)) {
                        problems +=
                            "${file.relativeTo(root())}:${n + 1}: unguarded `$api` → wrap it in systemCall { } (or runCatching / try)"
                    }
                }
                offset += line.length + 1
            }
        }
        if (problems.isNotEmpty()) fail("Unguarded system calls can crash Blink on real phones:\n" + problems.joinToString("\n"))
    }
}
