package com.blink.launcher.core.model

/** Fast-scroll section of a label, grouped by script so Latin, Hebrew and digits each get their run. */
sealed interface ScriptIndex : Comparable<ScriptIndex> {
    val order: Int
    val letter: String

    data class Latin(
        override val letter: String,
    ) : ScriptIndex {
        override val order = 0
    }

    data class Hebrew(
        override val letter: String,
    ) : ScriptIndex {
        override val order = 1
    }

    data object Digit : ScriptIndex {
        override val order = 2
        override val letter = "#"
    }

    data object Other : ScriptIndex {
        override val order = 3
        override val letter = "…"
    }

    override fun compareTo(other: ScriptIndex): Int = compareValuesBy(this, other, { it.order }, { it.letter })

    companion object {
        private val finals = mapOf('ך' to 'כ', 'ם' to 'מ', 'ן' to 'נ', 'ף' to 'פ', 'ץ' to 'צ')

        fun of(label: String): ScriptIndex {
            val ch = label.trimStart().firstOrNull() ?: return Other
            return when {
                ch in 'a'..'z' || ch in 'A'..'Z' -> {
                    Latin(ch.uppercase())
                }

                ch in 'א'..'ת' -> {
                    Hebrew((finals[ch] ?: ch).toString())
                }

                ch.isDigit() -> {
                    Digit
                }

                ch.isLetter() && Character.UnicodeScript.of(ch.code) == Character.UnicodeScript.LATIN -> {
                    Latin(
                        java.text.Normalizer
                            .normalize(ch.toString(), java.text.Normalizer.Form.NFD)
                            .take(1)
                            .uppercase(),
                    )
                }

                else -> {
                    Other
                }
            }
        }
    }
}
