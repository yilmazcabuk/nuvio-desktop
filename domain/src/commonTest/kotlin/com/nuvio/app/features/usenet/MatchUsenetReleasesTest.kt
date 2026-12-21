package com.nuvio.app.features.usenet

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MatchUsenetReleasesTest {
    private val rules = MatchUsenetReleases({ it }, { it }, Char::isLetter) { error("No ranking requested") }

    @Test fun boundedIdSearchRequiresSeasonAndEpisodeAndRejectsContradictoryNumbering() {
        val series = UsenetSearchRequest(imdbId = "tt123", series = true)
        assertNull(rules.lookup(series, NewznabCapabilities(), wholeSeason = true))
        val lookup = series.copy(season = 2, episode = 3)
        assertEquals("imdbid" to "123", rules.lookup(lookup, NewznabCapabilities(), true)?.id)
        assertFalse(rules.matches(UsenetRelease("Example.S02E04", "a"), lookup, idSearch = true))
        assertTrue(rules.matches(UsenetRelease("Example.S02E02-E05", "b"), lookup, idSearch = true))
    }

    @Test fun seasonPacksShareBytesAcrossEpisodesAndYearMismatchRejectsAMovie() {
        val pack = UsenetRelease("Example.S01-S03", "a", size = 1800)
        assertEquals(100L, pack.episodeSize(mapOf(1 to 5, 2 to 6, 3 to 7)))
        val movie = UsenetSearchRequest(title = "Example", year = 2019)
        assertTrue(rules.idResultsOf(movie, listOf(UsenetRelease("Example.2009", "b"))).isEmpty())
    }

    @Test fun hostValidationSupportsIpv6AndRejectsBrokenLabels() {
        assertTrue(isValidHost("[::1]"))
        assertFalse(isValidHost("broken..name"))
    }
}
