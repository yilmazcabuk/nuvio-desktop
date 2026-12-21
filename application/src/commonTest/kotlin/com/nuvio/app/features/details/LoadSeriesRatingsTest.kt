package com.nuvio.app.features.details

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class LoadSeriesRatingsTest {
    private val episodes = listOf(AddonEpisodeAirDate(1, 1, null))

    @Test
    fun embeddedIdsAreUsedBeforeMakingAnyExternalLookup() = runTest {
        val load = LoadSeriesRatings(
            resolveTmdbId = { _, _, _ -> error("unexpected lookup") },
            ratings = LoadEpisodeRatings(this, { 0L }) { tmdbId ->
                assertEquals(42, tmdbId)
                listOf(ExternalEpisodeRating(1, 1, null, 8.5))
            },
        )
        assertEquals(
            mapOf((1 to 1) to 8.5),
            load("tt123", "series", null, "TMDB:42:1", "series", episodes),
        )
    }

    @Test
    fun fallbackUsesRouteTypeAndForwardsTheExplicitImdbId() = runTest {
        val lookups = mutableListOf<Triple<String, String, String?>>()
        val load = LoadSeriesRatings(
            resolveTmdbId = { id, type, fallback ->
                lookups += Triple(id, type, fallback)
                if (id == "route") "7" else "invalid"
            },
            ratings = LoadEpisodeRatings(this, { 0L }) { tmdbId ->
                assertEquals(7, tmdbId)
                emptyList()
            },
        )
        load("meta", "series", "tt42", "route", "tv", episodes)
        assertEquals(
            listOf<Triple<String, String, String?>>(Triple("meta", "series", "tt42"), Triple("route", "tv", "tt42")),
            lookups,
        )
    }

    @Test
    fun unsupportedTypesAndUnnumberedEpisodesSkipLookups() = runTest {
        val load = LoadSeriesRatings(
            resolveTmdbId = { _, _, _ -> error("unexpected lookup") },
            ratings = LoadEpisodeRatings(this, { 0L }) { error("unexpected ratings") },
        )
        assertEquals(emptyMap(), load("meta", "anime", null, "route", "tv", episodes))
        assertEquals(emptyMap(), load("meta", "series", null, "route", "tv", emptyList()))
    }
}
