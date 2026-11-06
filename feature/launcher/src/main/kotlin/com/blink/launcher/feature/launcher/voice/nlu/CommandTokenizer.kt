package com.blink.launcher.feature.launcher.voice.nlu

import java.util.Locale

/** Exact UTF-16 offsets into the original text; mirrors v3/common.py tokenization. */
object CommandTokenizer {
    data class Token(
        val value: String,
        val start: Int,
        val end: Int,
    )

    fun tokenize(text: String): List<Token> {
        val raw = ArrayList<Token>()
        var offset = 0
        while (offset < text.length) {
            val cp = text.codePointAt(offset)
            val start = offset
            offset += Character.charCount(cp)
            if (hebrew(cp) || cp in 0x3400..0x9fff) {
                raw += Token(text.substring(start, offset).lowercase(Locale.ROOT), start, offset)
            } else if (alphanumeric(cp)) {
                while (offset < text.length) {
                    val next = text.codePointAt(offset)
                    if (!alphanumeric(next) || hebrew(next) || next in 0x3400..0x9fff) break
                    offset += Character.charCount(next)
                }
                raw += Token(text.substring(start, offset).lowercase(Locale.ROOT), start, offset)
            } else if (cp != '_'.code && !space(cp)) {
                raw += Token(text.substring(start, offset).lowercase(Locale.ROOT), start, offset)
            }
        }
        val result = ArrayList<Token>()
        var i = 0
        while (i < raw.size) {
            val first = raw[i]
            if (first.value.codePointCount(0, first.value.length) == 1 && hebrew(first.value.codePointAt(0))) {
                var end = first.end
                var j = i + 1
                while (j < raw.size && raw[j].start == end && raw[j].value.length == 1 && hebrew(raw[j].value[0].code)) {
                    end = raw[j].end
                    j++
                }
                result += first
                if (end > first.end) result += Token(text.substring(first.end, end).lowercase(Locale.ROOT), first.end, end)
                i = j
            } else {
                result += first
                i++
            }
        }
        return result
    }

    private fun hebrew(cp: Int) = cp in 0x05d0..0x05ea || cp in 0x0591..0x05c7

    private fun space(cp: Int) = Character.isWhitespace(cp) || Character.isSpaceChar(cp) || cp == 0x85

    private fun alphanumeric(cp: Int): Boolean {
        val type = Character.getType(cp)
        return Character.isLetterOrDigit(cp) || type == Character.LETTER_NUMBER.toInt() || type == Character.OTHER_NUMBER.toInt()
    }
}
