package com.blink.launcher

import timber.log.Timber

/** Debug builds only: logging. LeakCanary joins here once there is state worth leaking. */
internal object DebugTools {
    fun install() {
        Timber.plant(Timber.DebugTree())
    }
}
