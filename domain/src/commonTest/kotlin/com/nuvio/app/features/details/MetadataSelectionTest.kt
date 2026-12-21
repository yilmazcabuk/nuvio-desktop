package com.nuvio.app.features.details

import com.nuvio.app.features.streams.StreamItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MetadataSelectionTest {
    private val a = StreamItem(addonId = "test", addonName = "Test", url = "https://example.test/a")
    private val b = StreamItem(addonId = "test", addonName = "Test", url = "https://example.test/b")
    private val series = MetaDetails(
        "show", "series", "Show",
        videos = listOf(
            MetaVideo("alias:1:2", "One", season = 1, episode = 1, streams = listOf(a)),
            MetaVideo("show:1:2", "Two", season = 1, episode = 2, streams = listOf(b)),
        ),
    )

    @Test
    fun embeddedStreamsPreferExactIdBeforeEpisodeOrSeriesFallback() {
        assertEquals(listOf(a), series.embeddedStreams("alias:1:2"))
        assertEquals(listOf(b), series.embeddedStreams("other:1:2"))
        assertEquals(listOf(a), series.embeddedStreams("alias"))
        assertEquals(listOf(a, b), series.copy(id = "parent").embeddedStreams("parent"))
        assertEquals(emptyList(), series.embeddedStreams("unknown"))
    }

    @Test
    fun relatedProviderRespectsSupportedMediaAndFallback() {
        val options = RelatedTitleOptions(useTrakt = true, useSimkl = false, useTmdb = true)
        val channel = series.copy(type = "channel")
        assertEquals(MoreLikeThisSource.TRAKT, options.source(series, "movie"))
        assertEquals(MoreLikeThisSource.TRAKT, options.source(channel, "film"))
        assertEquals(MoreLikeThisSource.TMDB, options.source(channel, "channel"))
        assertNull(options.copy(useTmdb = false).source(channel, "channel"))
    }
}
