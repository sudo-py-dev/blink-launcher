package com.blink.launcher.core.data.system

import android.annotation.SuppressLint
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Pulls down the notification shade. No public API exists for this; it can break on a new Android. */
class SystemShade
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        /** False when the platform refused; callers fall back to search. */
        @SuppressLint("WrongConstant", "PrivateApi")
        fun expandNotifications(): Boolean =
            runCatching {
                val service = context.getSystemService("statusbar") ?: return false
                Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(service)
            }.isSuccess
    }
