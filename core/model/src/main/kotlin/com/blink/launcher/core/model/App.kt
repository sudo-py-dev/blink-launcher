package com.blink.launcher.core.model

/** A launchable app as Blink shows it (label already resolved; icons live in the icon cache). */
data class App(
    val key: AppKey,
    val label: String,
    val isWorkProfile: Boolean,
)
