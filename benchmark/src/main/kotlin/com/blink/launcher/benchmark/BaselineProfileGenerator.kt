package com.blink.launcher.benchmark

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Baseline Profile for the journeys that matter: home → arc → launch, home → search → launch. */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule val rule = BaselineProfileRule()

    @Test fun generate() =
        rule.collect(packageName = PACKAGE, includeInStartupProfile = true) {
            startHome()
            openArc()
            openDrawer()
            typeQuery("ma")
            device.pressBack()
        }
}
