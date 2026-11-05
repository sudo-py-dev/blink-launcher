package com.blink.launcher.core.model

/** Where a launch came from; every launch is logged with its source and time-to-launch. */
enum class LaunchSource {
    Gesture,
    LetterRail,
    Dock,
    Search,
    Drawer,
    Widget,
    Shortcut,
    PredictionRow,

    /** Imported from usage access: launched outside Blink (notifications, other apps). */
    Usage,
}
