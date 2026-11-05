package com.blink.launcher

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class BlinkApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        DebugTools.install()
    }
}
