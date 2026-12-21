package com.nuvio.app.features.home

import com.nuvio.app.features.watching.domain.WatchingCompletedEpisode
import com.nuvio.app.features.watching.domain.WatchingContentRef
import com.nuvio.app.features.watching.domain.WatchingProgressRecord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class HomeNextUpPlanTest {
    private val show = WatchingContentRef("series", "show")

    @Test
    fun ordersValidCompletionsByRecencyThenSeasonAndEpisode() {
        val candidates = homeNextUpCandidates(
            mapOf(
                show to WatchingCompletedEpisode(1, 1, 10),
                WatchingContentRef("TV", "second") to WatchingCompletedEpisode(1, 2, 10),
                show.copy(id = "first") to WatchingCompletedEpisode(2, 1, 10),
                show.copy(id = "newest") to WatchingCompletedEpisode(1, 1, 12),
                show.copy(id = "tmdb:") to WatchingCompletedEpisode(1, 2, 30),
                show.copy(id = "special") to WatchingCompletedEpisode(0, 2, 30),
                WatchingContentRef("movie", "movie") to WatchingCompletedEpisode(1, 2, 30),
            ),
        )
        assertEquals(listOf("newest", "first", "second", "show"), candidates.map { it.content.id })
        assertFalse(isHomeNextUpEpisode("series", "show", 1, null))
    }

    @Test
    fun onlyPlaybackAtOrAfterTheLatestCompletionSuppressesNextUp() {
        val completions = listOf(
            CompletedSeriesCandidate(show, 2, 1, 20),
            CompletedSeriesCandidate(show.copy(type = "tv"), 1, 1, 10),
        )
        val older = WatchingProgressRecord(show, "video", lastUpdatedEpochMs = 19)
        val tied = older.copy(lastUpdatedEpochMs = 20)
        val other = older.copy(content = show.copy(id = "other"))
        assertEquals(setOf("other"), suppressedHomeNextUpSeries(listOf(older, other), completions))
        assertEquals(setOf("show"), suppressedHomeNextUpSeries(listOf(tied), completions))
    }
}
