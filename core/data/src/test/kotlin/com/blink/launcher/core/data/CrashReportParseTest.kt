package com.blink.launcher.core.data

import com.blink.launcher.core.data.crash.CrashLog
import com.blink.launcher.core.data.crash.CrashReport
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CrashReportParseTest {
    private fun file(
        name: String,
        text: String,
    ): File = File(createTempDirectory().toFile(), name).apply { writeText(text) }

    @Test fun readsTheCurrentFormat() {
        val text =
            """
            blink-report v2
            kind: handled
            time: 1762430000000
            thread: DefaultDispatcher-worker-1
            error: java.lang.IllegalStateException
            message: Widget host: not listening
            root cause: android.os.DeadObjectException:
            android: 16 (API 36), security patch 2026-10-05
            device: Xiaomi 2511FPC34G (tide)

            java.lang.IllegalStateException: Widget host: not listening
            	at com.blink.launcher.Foo.bar(Foo.kt:1)
            """.trimIndent()
        val report = CrashLog.parse(file("crash-1762430000000.txt", text))

        assertEquals(CrashReport.Kind.Handled, report.kind)
        assertEquals(1_762_430_000_000, report.time)
        assertEquals("IllegalStateException", report.errorName)
        assertEquals("Widget host: not listening", report.message)
        assertEquals("android.os.DeadObjectException:", report.rootCause)
        assertEquals(listOf("android", "device"), report.device.map { it.first })
        assertEquals("Xiaomi 2511FPC34G (tide)", report.device.last().second)
        assertEquals(true, report.trace.startsWith("java.lang.IllegalStateException"))
        assertEquals(text, report.raw)
    }

    @Test fun readsReportsWrittenByOlderVersions() {
        val text =
            """
            time=1762400000000 thread=main
            app=0.2.0-beta android=36 device=Xiaomi 2511FPC34G
            java.lang.NullPointerException: icon was null
            	at com.blink.launcher.Foo.bar(Foo.kt:1)
            """.trimIndent()
        val report = CrashLog.parse(file("crash-1762400000000.txt", text))

        assertEquals(CrashReport.Kind.Crash, report.kind)
        assertEquals(1_762_400_000_000, report.time)
        assertEquals("main", report.thread)
        assertEquals("NullPointerException", report.errorName)
        assertEquals("icon was null", report.message)
        assertNull(report.rootCause)
        assertEquals(mapOf("app" to "0.2.0-beta", "android" to "36", "device" to "Xiaomi 2511FPC34G"), report.device.toMap())
    }
}
