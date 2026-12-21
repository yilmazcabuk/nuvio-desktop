package com.nuvio.app.features.tmdb

import com.nuvio.app.features.details.MetaDetails
import com.nuvio.app.features.details.MetaVideo
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class EnrichMetadataTest {
    @Test
    fun honorsOptOutAndResolvesMissingIdsBeforeRequestingDistinctSeasons() = runTest {
        val lookups = mutableListOf<String>()
        val seasons = mutableListOf<Int>()
        val workflow = EnrichMetadata(
            ensureTmdbId = { id, _, _ -> lookups += id; "45".takeIf { id == "fallback" } },
            fetchEnrichment = { _, _, _, _ -> null },
            fetchEpisodeEnrichment = { _, requested, _ ->
                seasons += requested
                mapOf((1 to 2) to TmdbEpisodeEnrichment("New", null, null, airDate = null, runtimeMinutes = null))
            },
            prefersTmdb = { error("No recommendations were fetched") },
        )
        val meta = MetaDetails("local", "series", "Title", videos = listOf(
            MetaVideo("1", "First", season = 1, episode = 1),
            MetaVideo("2", "Second", season = 1, episode = 2),
        ))
        assertSame(meta, workflow.enrichMeta(meta, "fallback", TmdbSettings()))
        val result = workflow.enrichMeta(meta, "fallback", TmdbSettings(enabled = true))
        assertEquals(listOf("local", "fallback"), lookups)
        assertEquals(listOf(1), seasons)
        assertEquals(listOf("First", "New"), result.videos.map { it.title })
    }
}
