package com.blink.launcher.core.model

/** Something the arc can offer: an app, or one of its shortcuts ("Navigate home" at 18:00). */
sealed interface SlotTarget {
    /** Flattened AppKey, "s:" + flattened ShortcutKey, or a [contactId]; the id used by the launch log. */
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

    /**
     * Something you do with a person: call, text, or open their chat in a messenger. Learned from
     * actions started in Blink's search and voice commands, like any other launch.
     */
    data class ContactTarget(
        val lookupKey: String,
        val name: String,
        val action: ContactAction,
        val photoUri: String? = null,
        /** For [ContactAction.Messenger]: which app. */
        val messenger: Messenger? = null,
    ) : SlotTarget {
        override val id: String get() = contactId(lookupKey, action)
        override val label: String get() = name
    }

    companion object {
        fun shortcutId(key: ShortcutKey) = "s:" + key.flatten()

        /** "c:Call:lookupKey"; the launch log stores person actions under these ids. */
        fun contactId(
            lookupKey: String,
            action: ContactAction,
        ) = "c:${action.name}:$lookupKey"

        /** The person and action behind a [contactId], or null for other ids. */
        fun parseContactId(id: String): Pair<ContactAction, String>? {
            if (!id.startsWith("c:")) return null
            val rest = id.removePrefix("c:")
            val action = runCatching { ContactAction.valueOf(rest.substringBefore(':')) }.getOrNull() ?: return null
            return action to rest.substringAfter(':')
        }
    }
}
