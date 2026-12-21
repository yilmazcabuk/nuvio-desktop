package com.nuvio.app.features.usenet

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SearchUsenetTest {
    private val matcher = MatchUsenetReleases({ it }, { it }, Char::isLetter) { error("no custom ranking") }

    private class Index(override val priority: Int) : ReleaseIndexer {
        override val id = priority.toString()
        override val name = id
        override val enabled = true
        override val apiUrl = "https://example.test"
        override val apiPath = ""
        override val fetchResultsLimit: Int? = null
    }

    private class Settings(override val indexers: List<Index>) : UsenetSearchSettings<Index> {
        override val providers = emptyList<UsenetProviderDetails>()
        override val enabled = true
        override val maxResults = 10
        override val indexerResultsLimit = 0
        override val indexerFallback = true
        override val hideDuplicates = true
        override val availableFirst = true
        override val progressiveResults = false
        override val excludeLowQuality = true
        override val excludeFullDisc = false
        override val minResolution = 0
        override val maxSizeGb = 0
        override val maxAgeDays = 0
        override val ranking = StreamRankingSettings()
        override val sort = UsenetSort.QUALITY
    }

    private val metadata = object : UsenetMetadataSource {
        override suspend fun series(tmdbId: String?, videoId: String): UsenetSeriesDetails? = null
        override suspend fun title(imdbId: String?, tmdbId: String?, videoId: String, series: Boolean,
            details: UsenetSeriesDetails?) = UsenetTitleMetadata(title = "Movie", originalTitle = "Original")
    }

    @Test
    fun isolatesFailuresRetriesByTitleAndStopsAfterFirstTierWithListedResults() = runTest {
        val attempts = mutableListOf<String>()
        val failures = mutableListOf<String>()
        val pages = mutableListOf<UsenetSearchPage>()
        val client = object : UsenetReleaseSearch<Index> {
            override suspend fun capabilities(indexer: Index, live: Boolean) = NewznabCapabilities()
            override fun byId(indexer: Index, request: UsenetSearchRequest, caps: NewznabCapabilities) =
                request.imdbId != null
            override suspend fun search(indexer: Index, request: UsenetSearchRequest, caps: NewznabCapabilities,
                results: Int): List<UsenetRelease> {
                attempts += indexer.id + ":" + (request.title ?: request.imdbId)
                if (indexer.priority == 1) error("unreachable")
                if (request.title != "Original") return emptyList()
                delay(SearchUsenet.COMPLETE_RESULTS_WAIT_MS + 10)
                return listOf(UsenetRelease("Original.2020.1080p", "nzb", indexerId = indexer.id))
            }
        }
        SearchUsenet(client, metadata, matcher, day = { null }, now = { 0L }).search(
            Settings(listOf(Index(1), Index(2), Index(3))), UsenetSearchRequest(imdbId = "tt123"), "tt123",
            failure = { index, _ -> failures += index.id }, showPage = { pages += it },
        )
        assertEquals(listOf("1"), failures)
        assertEquals(listOf("1:tt123", "2:tt123", "2:Movie", "2:Original"), attempts)
        assertTrue(pages.any { it.loading })
        assertEquals(false, pages.last().loading)
        assertEquals("nzb", pages.last().releases.single().nzbUrl)
    }

    @Test
    fun seasonFallbackRequiresMatchingEpisodeOrPackAndKeepsCancellation() = runTest {
        val request = UsenetSearchRequest(series = true, season = 1, episode = 2)
        val season = listOf(UsenetRelease("Show.S01E02", "a"), UsenetRelease("Show.S01E03", "b"))
        val found = searchEpisodeAndSeason(request, matcher, { season }, { error("episode failed") })
        assertEquals(listOf("a"), found.map { it.nzbUrl })
        assertFailsWith<CancellationException> {
            searchEpisodeAndSeason(request, matcher, { season }, { throw CancellationException() })
        }
    }
}
