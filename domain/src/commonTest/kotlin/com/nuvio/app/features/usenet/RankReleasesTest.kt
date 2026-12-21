package com.nuvio.app.features.usenet

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class RankReleasesTest {
    @Test fun selectedLanguageGoesFirstWithEqualPriorityAndDefaultSize() {
        val profile = StreamRankingSettings(StreamRankingPreset.BALANCED, preferredLanguage = "ja").profile()!!
        val sorter = StreamRankingEngine(profile, { true }) { Regex(it, RegexOption.IGNORE_CASE)::containsMatchIn }
        fun item(title: String) = StreamRankingCandidate(title, StreamRankingFacts.parse(title), title)
        val result = sorter.rank(listOf(item("Movie.EN.1080p"), item("Movie.Japanese.1080p")), 1)
        assertEquals("Movie.Japanese.1080p", result.first().candidate.value)
    }

    @Test fun validationRejectsDuplicatePrioritiesAndInvalidPatternsBeforeRanking() {
        val sort = StreamRankingSort(StreamRankingKey.SIZE)
        assertFailsWith<IllegalArgumentException> { StreamRankingProfile(sort = listOf(sort, sort)).validate { true } }
        val condition = StreamRankingCondition(operator = StreamRankingOperator.MATCHES, value = "unsupported")
        assertFailsWith<IllegalArgumentException> { condition.validate { false } }
        assertTrue(builtInUsenetCanSearch("series", "tmdb:1:2:4"))
    }
}
