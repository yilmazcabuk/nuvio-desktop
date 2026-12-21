package com.nuvio.app.features.tmdb

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TmdbMetadataServiceTest {
    @Test
    fun `network browse falls back CJK titles to English`() {
        val localizedResults = listOf(
            TmdbDiscoverResult(
                id = 57775,
                name = "ちびまる子ちゃん",
                originalName = "ちびまる子ちゃん",
                posterPath = "/maruko.jpg",
                firstAirDate = "1990-01-07",
            ),
            TmdbDiscoverResult(
                id = 37854,
                name = "One Piece",
                originalName = "ワンピース",
                posterPath = "/op.jpg",
                firstAirDate = "1999-10-20",
            ),
        )
        val englishResults = listOf(
            TmdbDiscoverResult(
                id = 57775,
                name = "Chibi Maruko-chan",
                originalName = "ちびまる子ちゃん",
                posterPath = "/maruko.jpg",
            ),
        )

        val candidates = localizedResults.map { it.toCandidate() }
        assertTrue(candidates.needsEnglishTitles("tr-TR"))
        val englishTitles = englishResults.map { it.toCandidate() }.englishTitlesById()
        val page = candidates.entityRailPage(TmdbEntityMediaType.TV, "tr-TR", englishTitles, 1, 2)
        assertEquals(listOf("Chibi Maruko-chan", "One Piece"), page.items.map { it.name })
        assertEquals(listOf("1990", "1999"), page.items.map { it.releaseInfo })
        assertEquals("https://image.tmdb.org/t/p/w500/maruko.jpg", page.items.first().poster)
        assertTrue(page.hasMore)
    }
}
