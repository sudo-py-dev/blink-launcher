package com.blink.launcher.benchmark

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The plan's performance budgets: cold start ≤ 600 ms, home re-entry ≤ 100 ms with 0 janky
 * frames, drawer + keyboard with no frame over 8.3 ms at P95, search typing.
 */
@RunWith(AndroidJUnit4::class)
class LauncherBenchmarks {
    @get:Rule val rule = MacrobenchmarkRule()

    @Test fun coldStart() =
        rule.measureRepeated(
            PACKAGE,
            listOf(StartupTimingMetric()),
            CompilationMode.Partial(),
            StartupMode.COLD,
            iterations = 10,
        ) {
            startHome()
        }

    @Test fun homeReentry() =
        rule.measureRepeated(
            PACKAGE,
            listOf(StartupTimingMetric(), FrameTimingMetric()),
            CompilationMode.Partial(),
            StartupMode.WARM,
            iterations = 10,
        ) {
            startHome()
        }

    @Test fun drawerWithKeyboard() =
        rule.measureRepeated(
            PACKAGE,
            listOf(
                FrameTimingMetric(),
            ),
            CompilationMode.Partial(),
            iterations = 10,
            setupBlock = {
                startHome()
            },
        ) {
            openDrawer()
            device.pressBack()
        }

    @Test fun searchTyping() =
        rule.measureRepeated(
            PACKAGE,
            listOf(
                FrameTimingMetric(),
            ),
            CompilationMode.Partial(),
            iterations = 10,
            setupBlock = {
                startHome()
                openDrawer()
            },
        ) {
            typeQuery("whatsapp")
        }

    @Test fun arcOpen() =
        rule.measureRepeated(
            PACKAGE,
            listOf(
                FrameTimingMetric(),
            ),
            CompilationMode.Partial(),
            iterations = 10,
            setupBlock = {
                startHome()
            },
        ) {
            openArc()
        }
}
