package com.blink.launcher.feature.launcher.voice.nlu

import org.junit.Assert.assertEquals
import org.junit.Test

class CommandTokenizerParityTest {
    @Test fun matchesPythonOffsets() {
        assertEquals(
            listOf(
                CommandTokenizer.Token("ה", 0, 1),
                CommandTokenizer.Token("תקשר", 1, 5),
                CommandTokenizer.Token("ל", 6, 7),
                CommandTokenizer.Token("מירה", 7, 11),
                CommandTokenizer.Token("א", 12, 13),
                CommandTokenizer.Token("רז", 13, 15),
            ),
            CommandTokenizer.tokenize("התקשר למירה ארז"),
        )
        assertEquals(
            listOf(
                CommandTokenizer.Token("🙂", 0, 2),
                CommandTokenizer.Token("open", 3, 7),
                CommandTokenizer.Token("zoé", 8, 11),
                CommandTokenizer.Token("notes", 12, 17),
            ),
            CommandTokenizer.tokenize("🙂 open Zoé Notes"),
        )
        assertEquals(
            listOf(
                CommandTokenizer.Token("请", 0, 1),
                CommandTokenizer.Token("打", 1, 2),
                CommandTokenizer.Token("开", 2, 3),
                CommandTokenizer.Token("amber", 3, 8),
                CommandTokenizer.Token("notes", 9, 14),
                CommandTokenizer.Token("。", 14, 15),
            ),
            CommandTokenizer.tokenize("请打开Amber Notes。"),
        )
        assertEquals(
            listOf(CommandTokenizer.Token("позвони", 0, 7), CommandTokenizer.Token("нине", 8, 12)),
            CommandTokenizer.tokenize("позвони Нине"),
        )
        assertEquals(
            listOf(
                CommandTokenizer.Token("n", 0, 1),
                CommandTokenizer.Token("’", 1, 2),
                CommandTokenizer.Token("ouvre", 2, 7),
                CommandTokenizer.Token("pas", 8, 11),
                CommandTokenizer.Token("carnet", 12, 18),
                CommandTokenizer.Token("doré", 19, 23),
            ),
            CommandTokenizer.tokenize("n’ouvre pas Carnet Doré"),
        )
        assertEquals(
            listOf(
                CommandTokenizer.Token("e", 0, 1),
                CommandTokenizer.Token("́", 1, 2),
                CommandTokenizer.Token("my", 4, 6),
                CommandTokenizer.Token("app", 7, 10),
                CommandTokenizer.Token("+", 11, 12),
                CommandTokenizer.Token("1", 12, 13),
                CommandTokenizer.Token("(", 14, 15),
                CommandTokenizer.Token("202", 15, 18),
                CommandTokenizer.Token(")", 18, 19),
                CommandTokenizer.Token("555", 20, 23),
                CommandTokenizer.Token("-", 23, 24),
                CommandTokenizer.Token("0147", 24, 28),
            ),
            CommandTokenizer.tokenize("é _my_app +1 (202) 555-0147"),
        )
        assertEquals(
            listOf(
                CommandTokenizer.Token("א", 0, 1),
                CommandTokenizer.Token("ֵל", 1, 3),
                CommandTokenizer.Token("ת", 4, 5),
                CommandTokenizer.Token("פתח", 5, 8),
            ),
            CommandTokenizer.tokenize("אֵל תפתח"),
        )
        assertEquals(
            listOf(CommandTokenizer.Token("a", 1, 2), CommandTokenizer.Token("b", 3, 4), CommandTokenizer.Token("c", 5, 6)),
            CommandTokenizer.tokenize(" AB\u001cC"),
        )
        assertEquals(
            listOf(
                CommandTokenizer.Token("i̇stanbul", 0, 8),
                CommandTokenizer.Token("ος", 9, 11),
                CommandTokenizer.Token("ⅷ", 12, 13),
                CommandTokenizer.Token("²", 14, 15),
            ),
            CommandTokenizer.tokenize("İSTANBUL ΟΣ Ⅷ ²"),
        )
    }
}
