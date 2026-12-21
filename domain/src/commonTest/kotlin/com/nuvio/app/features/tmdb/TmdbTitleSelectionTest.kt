package com.nuvio.app.features.tmdb

import com.nuvio.app.features.home.PosterShape
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TmdbTitleSelectionTest {
    private val show = TmdbTitleCandidate(
        id = 1, mediaType = "tv", name = "日本語", originalName = "原作", poster = "poster", backdrop = "art",
        firstAirDate = "2020-01-02", voteAverage = 7.0,
    )

    @Test
    fun selectsFirstUsableEnglishTitleAndPreservesCjkForNativeLanguages() {
        assertTrue(listOf(show).needsEnglishTitles("fr-FR"))
        assertFalse(listOf(show).needsEnglishTitles("ja"))
        assertFalse(listOf(show).needsEnglishTitles("en"))
        val english = listOf(show, show.copy(title = "  ", name = " English "), show.copy(name = "Later")).englishTitlesById()
        assertEquals(mapOf(1 to "English"), english)
        assertEquals("日本語", show.displayTitle("ja", english))
        assertEquals("English", show.displayTitle("fr-FR", english))
        assertEquals("Original", show.copy(originalName = "Original").displayTitle("fr-FR", english))
    }

    @Test
    fun ordersCreditsByRatingBeforeDeduplicationAndFiltersOnlyGuestAppearances() {
        val guest = show.copy(id = 2, genreIds = listOf(10767), character = "Guest")
        val host = guest.copy(id = 3, name = "Show", character = "Co-host")
        val higher = show.copy(name = "Top", voteAverage = 9.0, popularity = 5.0)
        val credits = TmdbFilmography(listOf(show, guest, host, higher), listOf(guest))
        val acting = credits.preferred("tv", "ja", emptyMap(), preferCrew = false)
        assertEquals(listOf("Top", "Show"), acting.map { it.name })
        assertEquals("2020", acting.first().releaseInfo)
        assertEquals(5.0, acting.first().popularity)
        assertEquals("tmdb:2", credits.preferred("tv", "ja", emptyMap(), preferCrew = true).single().id)
        assertTrue(credits.preferred("movie", "ja", emptyMap(), preferCrew = false).isEmpty())
    }

    @Test
    fun englishPersonFallbackFillsBiographyAndUsesCrewPreferencePerMedium() {
        val person = TmdbPersonProfile(null, "原作", null, null, null, null, null, null, "Writing")
        val english = person.copy(name = "Writer", biography = "Bio")
        val film = show.copy(mediaType = "movie", title = "Film", releaseDate = "2005-03")
        val credits = TmdbFilmography(listOf(show, film), listOf(film.copy(id = 5, title = "Written")))
        assertTrue(person.needsEnglishProfile("ja"))
        assertFalse(person.needsEnglishProfile("en"))
        assertFalse(person.copy(biography = "Bio").needsEnglishProfile("ja"))
        val detail = person.detail(99, "tr-TR", "Unknown", english, credits, mapOf(1 to "Series"), null)
        assertEquals(99, detail.tmdbId)
        assertEquals("Writer", detail.name)
        assertEquals("Bio", detail.biography)
        assertEquals("Written", detail.movieCredits.single().name)
        assertEquals("Series", detail.tvCredits.single().name)
    }

    @Test
    fun collectionUsesLandscapeArtworkAndMovesMissingDatesToTheEnd() {
        val parts = listOf(show.copy(title = "Later"), show.copy(title = "First", releaseDate = "2001"), show)
        val items = parts.collectionMovies()
        assertEquals(listOf("First", "Later"), items.map { it.name })
        assertEquals(PosterShape.Landscape, items.first().posterShape)
        assertEquals("art", items.first().poster)
        assertEquals("2001", items.first().releaseInfo)
    }

    @Test
    fun recommendationsAndDiscoverHaveDistinctArtworkLimitsAndPagination() {
        val items = (0..25).map { show.copy(id = it, title = " ", name = null, originalTitle = "Film", mediaType = null) }
        val recommended = items.recommendations("tv")
        assertEquals(12, recommended.size)
        assertEquals("Film", recommended.first().name)
        assertEquals("series", recommended.first().type)
        assertEquals("poster", recommended.first().poster)
        val page = items.entityRailPage(TmdbEntityMediaType.TV, "en", emptyMap(), 1, 2)
        assertEquals(20, page.items.size)
        assertTrue(page.hasMore)
        val missing = TmdbTitleCandidate(1, title = "No art")
        assertFalse(listOf(missing).entityRailPage(TmdbEntityMediaType.MOVIE, "en", emptyMap(), 1, 2).hasMore)
        assertEquals(200, TmdbEntityRailType.TOP_RATED.voteCountFloor())
        assertNull(TmdbEntityRailType.RECENT.voteCountFloor())
    }

    @Test
    fun networkBrowseExcludesMoviesAndUsesFallbackNamesForMissingHeaders() {
        assertFalse(TmdbEntityKind.NETWORK.supportsRail(TmdbEntityMediaType.MOVIE))
        assertTrue(TmdbEntityKind.NETWORK.supportsRail(TmdbEntityMediaType.TV))
        assertTrue(TmdbEntityKind.COMPANY.supportsRail(TmdbEntityMediaType.MOVIE))
        val header = tmdbEntityHeader(1, TmdbEntityKind.NETWORK, " ", "Network", "Unknown", headquarters = " ")
        assertEquals("Network", header.name)
        assertNull(header.secondaryLabel)
        assertEquals("Unknown", tmdbEntityHeader(2, TmdbEntityKind.COMPANY, null, null, "Unknown").name)
    }
}
