package com.nuvio.app.features.trakt

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TraktProgressProjectionTest {
    private val projection = TraktProgressProjection({ 10_000L }, String::toLongOrNull)
    private val media = TraktProgressMedia(TraktIds(trakt = 9, imdb = "tt1", tmdb = 2, slug = "show"), "Show")
    private val watched = TraktWatchedShow(
        media,
        "110",
        listOf(
            TraktWatchedSeason(0, listOf(TraktWatchedEpisode(1, 1, "500"))),
            TraktWatchedSeason(1, listOf(TraktWatchedEpisode(2, null, "170"), TraktWatchedEpisode(3, 1, null))),
            TraktWatchedSeason(2, listOf(TraktWatchedEpisode(4, 0, "350"))),
        ),
    )

    @Test
    fun ranksByLastPlayOrFurthestRegularEpisode() {
        val recent = assertNotNull(projection.mapWatchedShowSeed(watched, false))
        val furthest = assertNotNull(projection.mapWatchedShowSeed(watched, true))
        assertEquals(2, recent.episodeNumber)
        assertEquals(170L, recent.lastUpdatedEpochMs)
        assertEquals(3, furthest.episodeNumber)
        assertEquals(110L, furthest.lastUpdatedEpochMs)
    }

    @Test
    fun resolvesHiddenAliasesAndUpdatesOnlyUnambiguousEpisodes() {
        val index = buildTraktShowIndex(listOf(watched))
        assertEquals("show", index.paths["tmdb:2"])
        assertTrue(index.isHidden("tt1", setOf("tmdb:2")))
        assertTrue(index.isHidden("tt1:1:2", setOf("tt1")))
        assertFalse(index.isHidden("tt3", setOf("tmdb:2")))
        val updated = index.withWatchedEpisode("tt1", 1, 2, false)
        assertEquals(setOf(1 to 3), updated.episodesById["tmdb:2"])
        assertEquals(setOf(1 to 2, 1 to 3), index.episodesById["tmdb:2"])
        assertEquals(index, updated.withWatchedEpisode("tt1", 1, 2, true))
        val other = watched.copy(show = media.copy(ids = TraktIds(imdb = "tt1", tmdb = 99)))
        val ambiguous = buildTraktShowIndex(listOf(watched, other))
        assertNull(ambiguous.paths["tt1"])
        assertNull(ambiguous.episodesById["tt1"])
        assertFalse(ambiguous.isHidden("tt1", setOf("tmdb:2")))
    }

    @Test
    fun normalizesFractionsAndFallsBackToRankForMissingDates() {
        val item = TraktPlayback(2, 0.5f, "bad", media, null, null)
        val entry = assertNotNull(projection.mapPlaybackMovie(item, 3))
        assertEquals(50f, entry.progressPercent)
        assertEquals(7_000L, entry.lastUpdatedEpochMs)
        assertNull(projection.mapPlaybackMovie(item.copy(progress = Float.NaN), 0))
        assertNull(projection.mapPlaybackMovie(item.copy(progress = 0f), 0))
        assertTrue(assertNotNull(projection.mapPlaybackMovie(item.copy(progress = 90f), 0)).isCompleted)
        assertNull(projection.mapPlaybackEpisode(item, 0))
    }

    @Test
    fun historyDatesClampAndHonorLeapCenturies() {
        assertEquals("1970-01-01T00:00:00.000Z", epochMsToTraktIso(-1L))
        assertEquals("2000-02-29T00:00:00.000Z", epochMsToTraktIso(951_782_400_000L))
        assertEquals("2100-03-01T00:00:00.000Z", epochMsToTraktIso(4_107_542_400_000L))
    }
}
