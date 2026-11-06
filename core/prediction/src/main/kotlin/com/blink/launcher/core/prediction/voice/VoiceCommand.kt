package com.blink.launcher.core.prediction.voice

import com.blink.launcher.core.prediction.search.TextNormalizer

sealed interface VoiceCommand {
    data class Open(
        val name: String,
    ) : VoiceCommand

    data class Setting(
        val name: String,
    ) : VoiceCommand

    data class Call(
        val name: String,
    ) : VoiceCommand

    data class Message(
        val name: String,
    ) : VoiceCommand

    data class Search(
        val query: String,
    ) : VoiceCommand

    data object DeviceSettings : VoiceCommand

    data object LauncherSettings : VoiceCommand

    data object Home : VoiceCommand

    data object Help : VoiceCommand

    data object Unknown : VoiceCommand
}

/** Fixed grammar. Unrecognized text never turns into a call, a web search, or another action. */
object VoiceCommands {
    fun key(text: String): String = TextNormalizer.words(text).joinToString(" ")

    fun parse(raw: String): VoiceCommand {
        val text = key(raw)
        if (text in listOf("home", "go home", "cancel", "בית", "מסך הבית", "בטל", "ביטול")) return VoiceCommand.Home
        if (text in listOf("help", "commands", "עזרה", "פקודות")) return VoiceCommand.Help
        if (text in listOf("settings", "open settings", "הגדרות", "פתח הגדרות", "פתיחת הגדרות")) return VoiceCommand.DeviceSettings
        if (text in
            listOf(
                "launcher settings",
                "open launcher settings",
                "blink settings",
                "open blink settings",
                "הגדרות המשגר",
                "הגדרות בלינק",
                "פתח הגדרות בלינק",
            )
        ) {
            return VoiceCommand.LauncherSettings
        }
        val prefixes =
            listOf(
                "open settings for" to { s: String -> VoiceCommand.Setting(s) },
                "settings for" to { s: String -> VoiceCommand.Setting(s) },
                "הגדרות של" to { s: String -> VoiceCommand.Setting(s) },
                "call" to { s: String -> VoiceCommand.Call(s) },
                "dial" to { s: String -> VoiceCommand.Call(s) },
                "התקשר אל" to { s: String -> VoiceCommand.Call(s) },
                "התקשר ל" to { s: String -> VoiceCommand.Call(s) },
                "התקשר" to { s: String -> VoiceCommand.Call(s) },
                "חייג" to { s: String -> VoiceCommand.Call(s) },
                "send message to" to { s: String -> VoiceCommand.Message(s) },
                "message" to { s: String -> VoiceCommand.Message(s) },
                "text" to { s: String -> VoiceCommand.Message(s) },
                "שלח הודעה ל" to { s: String -> VoiceCommand.Message(s) },
                "שלח הודעה" to { s: String -> VoiceCommand.Message(s) },
                "search for" to { s: String -> VoiceCommand.Search(s) },
                "search" to { s: String -> VoiceCommand.Search(s) },
                "חפש" to { s: String -> VoiceCommand.Search(s) },
                "launch" to { s: String -> VoiceCommand.Open(s) },
                "open" to { s: String -> VoiceCommand.Open(s) },
                "פתח את" to { s: String -> VoiceCommand.Open(s) },
                "פתח" to { s: String -> VoiceCommand.Open(s) },
                "פתיחת" to { s: String -> VoiceCommand.Open(s) },
            )
        for ((prefix, make) in prefixes) {
            val normalizedPrefix = key(prefix)
            val attachedHebrew = normalizedPrefix.endsWith(" ל") && text.startsWith(normalizedPrefix)
            if (!text.startsWith("$normalizedPrefix ") && !attachedHebrew) continue
            val glued = attachedHebrew && !text.startsWith("$normalizedPrefix ")
            val wordsToSkip = normalizedPrefix.split(' ').size - if (glued) 1 else 0
            var name =
                Regex("[\\p{L}\\p{N}\\p{M}]+")
                    .findAll(raw)
                    .drop(wordsToSkip)
                    .joinToString(" ") { it.value.lowercase() }
            if (glued) name = name.removePrefix("ל")
            if (name.isEmpty()) return VoiceCommand.Unknown
            if (make(name) is VoiceCommand.Open && name.endsWith(" settings")) {
                return VoiceCommand.Setting(name.removeSuffix(" settings"))
            }
            if (make(name) is VoiceCommand.Open && name.startsWith(key("הגדרות") + " ")) {
                return VoiceCommand.Setting(name.removePrefix(key("הגדרות") + " "))
            }
            val command = make(name)
            if ('+' in raw && name.any(Char::isDigit) && name.all { it.isDigit() || it == ' ' }) {
                if (command is VoiceCommand.Call) return VoiceCommand.Call("+" + name.replace(" ", ""))
                if (command is VoiceCommand.Message) return VoiceCommand.Message("+" + name.replace(" ", ""))
            }
            return command
        }
        return VoiceCommand.Unknown
    }

    /** Exact names win; otherwise return every prefix/substring match for an explicit choice. */
    fun <T> matches(
        name: String,
        items: List<T>,
        label: (T) -> String,
    ): List<T> {
        val query = key(name)
        if (query.isEmpty()) return emptyList()
        val compact = query.replace(" ", "")
        val exact = items.filter { key(label(it)).replace(" ", "") == compact }
        if (exact.isNotEmpty()) return exact
        if (compact.length < 2) return emptyList()
        return items.filter { key(label(it)).contains(query) || key(label(it)).replace(" ", "").startsWith(compact) }
    }
}
