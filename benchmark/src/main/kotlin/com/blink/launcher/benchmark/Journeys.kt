package com.blink.launcher.benchmark

import android.content.Intent
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until

const val PACKAGE = "com.blink.launcher"
private const val WAIT_MS = 3_000L

/** Starts Blink as the home activity and waits for its first frame. */
fun MacrobenchmarkScope.startHome() {
    startActivityAndWait(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(PACKAGE))
}

/** Swipe up from the middle of home: the drawer opens with the keyboard. */
fun MacrobenchmarkScope.openDrawer() {
    val w = device.displayWidth
    val h = device.displayHeight
    device.swipe(w / 2, h * 3 / 4, w / 2, h / 4, 12)
    device.wait(Until.hasObject(By.pkg(PACKAGE).focused(true)), WAIT_MS)
}

/** Press and hold empty home, glide up onto slot 1, then cancel by gliding back. */
fun MacrobenchmarkScope.openArc() {
    val w = device.displayWidth
    val h = device.displayHeight
    device.swipe(w / 2, h / 2, w / 2, h / 2 - 1, 20)
    device.swipe(w / 2, h / 2, w / 2, h / 2 - 300, 40)
}

fun MacrobenchmarkScope.typeQuery(text: String) {
    text.forEach { device.executeShellCommand("input text $it") }
}
