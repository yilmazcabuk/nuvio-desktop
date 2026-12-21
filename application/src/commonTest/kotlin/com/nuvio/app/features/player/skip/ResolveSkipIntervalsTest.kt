package com.nuvio.app.features.player.skip

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ResolveSkipIntervalsTest {
    private val opening = SkipInterval(0.0, 60.0, "intro", "introdb")
    private val ending = SkipInterval(900.0, 970.0, "ed", "aniskip")

    private inner class Providers : SkipProviders {
        override var settings = SkipSettings(true, true, "client", false, "")
        override val introDbConfigured = true
        var requests = 0
        val episodes = mutableListOf<Int>()
        override suspend fun movieImdb(tmdbId: Int) = "tt123"
        override suspend fun resolveIds(source: String, id: String) = SkipProviderIds(10L, "anime", "tt123", "7", "8")
        override suspend fun resolveIdsForImdbEpisode(imdbId: String, season: Int, episode: Int) =
            resolveIds("imdb", imdbId)
        override suspend fun getEpisodeMapping(simklId: Long, type: String) = listOf(SkipEpisodeMapping(2, 5, 1))
        override suspend fun resolveEpisodeTvdb(source: String, id: String, episode: Int) = 2 to 5
        override suspend fun movieIntervals(imdbId: String) = listOf(opening)
        override suspend fun episodeIntervals(imdbId: String, season: Int, episode: Int): List<SkipInterval> {
            requests++
            assertEquals(2 to 5, season to episode)
            return listOf(opening)
        }
        override suspend fun aniSkipIntervals(malId: String, episode: Int): List<SkipInterval> {
            episodes += episode
            return listOf(opening.copy(type = "op", provider = "aniskip"), ending)
        }
        override suspend fun animeShows(anilistId: String, clientId: String) = listOf("9")
        override suspend fun animeEpisodes(showId: String, clientId: String) = listOf(
            AnimeEpisodeMarkers(1, timestamps = listOf(AnimeMarker(60.0, "Recap"), AnimeMarker(90.0, "Canon"))),
        )
        override suspend fun submitIntro(apiKey: String, submission: IntroSubmission) = error("No key")
        override fun clearCache() = Unit
    }

    @Test
    fun remapsEpisodeChoosesOneProviderPerCategoryAndCachesUntilCleared() = runTest {
        val providers = Providers()
        val lookup = ResolveSkipIntervals(providers)
        val expected = listOf(opening, ending, SkipInterval(60.0, 90.0, "recap", "animeskip"))
        repeat(2) { assertEquals(expected, lookup.getSkipIntervals("tt123", 2, 5)) }
        assertEquals(1, providers.requests)
        assertEquals(listOf(1), providers.episodes)
        lookup.clearCache()
        assertEquals(expected, lookup.getSkipIntervals("tt123", 2, 5))
        assertEquals(2, providers.requests)
    }

    @Test
    fun animeEntriesUseTheTvdbNumberOnlyForIntroDb() = runTest {
        val providers = Providers()
        val lookup = ResolveSkipIntervals(providers)
        assertEquals(lookup.getSkipIntervalsForMal("7", 1), lookup.getSkipIntervalsForKitsu("8", 1))
        assertEquals(listOf(1, 1), providers.episodes)
        assertEquals(2, providers.requests)
    }

    @Test
    fun disabledSkipsAvoidRequestsUnlessExplicitlyRequested() = runTest {
        val providers = Providers().apply { settings = settings.copy(skipIntroEnabled = false) }
        val lookup = ResolveSkipIntervals(providers)
        assertTrue(lookup.getSkipIntervals("tt123", 2, 5).isEmpty())
        assertEquals(0, providers.requests)
        assertEquals(listOf(opening), lookup.getMovieSkipIntervals("tmdb:9", null, requireSkipIntroEnabled = false))
    }
}
