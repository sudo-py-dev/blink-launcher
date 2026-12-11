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

    const val GRAM_BUCKETS = 4096
    const val GRAMS_PER_TOKEN = 8

    /** Hebrew without the vowel letters י/ו except a final one ("ישתי" and "שתי" agree); mirrors v4/common.py. */
    fun skeleton(token: String): String {
        if (token.none { it in '\u05D0'..'\u05EA' }) return token
        return buildString(token.length) {
            token.forEachIndexed { i, c -> if (i == token.lastIndex || (c != 'י' && c != 'ו')) append(c) }
        }
    }

    /**
     * Hashed character features of one token, exactly as in training (v4/common.py grams):
     * the Hebrew skeleton, then trigrams of "<token>" (first 4 and last 3 when long), each
     * FNV-1a over UTF-16 units into 1..[GRAM_BUCKETS]-1.
     */
    fun grams(token: String): IntArray {
        val padded = "<$token>"
        var tri = (0 until maxOf(1, padded.length - 2)).map { padded.substring(it, minOf(it + 3, padded.length)) }
        if (tri.size > GRAMS_PER_TOKEN - 1) tri = tri.take(4) + tri.takeLast(GRAMS_PER_TOKEN - 5)
        val keys = listOf("#" + skeleton(token)) + tri
        return IntArray(keys.size) { 1 + (fnv1a(keys[it]) % (GRAM_BUCKETS - 1).toUInt()).toInt() }
    }

    private fun fnv1a(text: String): UInt {
        var h = 0x811C9DC5u
        for (c in text) {
            h = h xor c.code.toUInt()
            h *= 0x01000193u
        }
        return h
    }

    private fun hebrew(cp: Int) = cp in 0x05d0..0x05ea || cp in 0x0591..0x05c7

    private fun space(cp: Int) = Character.isWhitespace(cp) || Character.isSpaceChar(cp) || cp == 0x85

    private fun alphanumeric(cp: Int): Boolean {
        val type = Character.getType(cp)
        return Character.isLetterOrDigit(cp) || type == Character.LETTER_NUMBER.toInt() || type == Character.OTHER_NUMBER.toInt()
    }
}
