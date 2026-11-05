package com.blink.launcher.core.model

/** Something the arc can offer: an app, or one of its shortcuts ("Navigate home" at 18:00). */
sealed interface SlotTarget {
    /** Flattened AppKey, or "s:" + flattened ShortcutKey; the id used by the launch log. */
    val id: String
    val label: String

    data class AppTarget(
        val app: App,
    ) : SlotTarget {
        override val id: String get() = app.key.flatten()
        override val label: String get() = app.label
    }

    data class ShortcutTarget(
        val shortcut: AppShortcut,
    ) : SlotTarget {
        override val id: String get() = shortcutId(shortcut.key)
        override val label: String get() = shortcut.shortLabel
    }

    companion object {
        fun shortcutId(key: ShortcutKey) = "s:" + key.flatten()
    }
}
