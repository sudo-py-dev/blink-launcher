package com.blink.launcher.core.prediction.search

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SearchLearningTest {
    @Test fun hebrewCameraPrefixesShareTwoManualChoices() {
        val history = mapOf("מצל" to mapOf("camera" to 1), "מצלמה" to mapOf("camera" to 1))
        for (query in listOf("מצל", "מצלמ", "מצלמה")) {
            assertEquals("camera", SearchLearning.preferred(SearchLearning.scores(query, history), setOf("camera")))
        }
    }

    @Test fun learningWorksInBothDirectionsWithoutStoringSyntheticVotes() {
        assertEquals(mapOf("camera" to 2), SearchLearning.scores("מצל", mapOf("מצלמה" to mapOf("camera" to 2))))
        assertEquals(mapOf("camera" to 2), SearchLearning.scores("מצלמה", mapOf("מצל" to mapOf("camera" to 2))))
    }

    @Test fun twoLetterStemsDoNotInheritBroadPreferences() {
        assertEquals(emptyMap(), SearchLearning.scores("ca", mapOf("camera" to mapOf("camera" to 20))))
        assertEquals(emptyMap(), SearchLearning.scores("camera", mapOf("ca" to mapOf("calendar" to 20))))
    }

    @Test fun oneChoiceOrConflictingEvidenceDoesNotAutoOpen() {
        assertNull(SearchLearning.preferred(mapOf("camera" to 1), setOf("camera")))
        assertNull(SearchLearning.preferred(mapOf("camera" to 2, "contact" to 1), setOf("camera", "contact")))
        assertNull(SearchLearning.preferred(mapOf("camera" to 2, "video" to 3), setOf("camera", "video")))
        assertEquals("camera", SearchLearning.preferred(mapOf("camera" to 3, "contact" to 1), setOf("camera", "contact")))
    }

    @Test fun hiddenOrUninstalledTargetsCannotWin() {
        assertNull(SearchLearning.preferred(mapOf("gone" to 100), setOf("camera")))
    }

    @Test fun exactAppCanIgnoreWeakerActionsButNotExactNameCollisions() {
        assertEquals("camera", SearchLearning.exactApp("מצלמה", mapOf("camera" to "מצלמה"), listOf("צילום וידאו", "מוקד מצלמות")))
        assertNull(SearchLearning.exactApp("מצלמה", mapOf("camera" to "מצלמה"), listOf("מצלמה")))
        assertNull(SearchLearning.exactApp("מצלמה", mapOf("one" to "מצלמה", "two" to "מצלמה"), emptyList()))
    }

    @Test fun normalizationAndEmptyQueriesAreConsistent() {
        assertEquals(mapOf("camera" to 2), SearchLearning.scores(" מַצְלֵמָה ", mapOf("מצלמה" to mapOf("camera" to 2))))
        assertEquals(emptyMap(), SearchLearning.scores(" ", mapOf("camera" to mapOf("camera" to 2))))
        assertNull(SearchLearning.exactApp(" ", mapOf("app" to ""), emptyList()))
    }

    @Test fun voiceChoicesStayOutOfTypedSearch() {
        val history = mapOf(SearchLearning.voiceKey("יוטיוב") to mapOf("youtube" to 3), "voi" to mapOf("voip" to 1))
        assertEquals(mapOf("voip" to 1), SearchLearning.scores("voice", history))
        assertEquals("voice:יוטיוב", SearchLearning.voiceKey(" יוטיוב "))
    }
}
