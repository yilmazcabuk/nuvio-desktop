package com.nuvio.app.features.watching.application

import com.nuvio.app.features.watching.domain.WatchingCompletedEpisode
import com.nuvio.app.features.watching.domain.WatchingContentRef
import com.nuvio.app.features.watching.domain.WatchingProgressRecord
import com.nuvio.app.features.watching.domain.WatchingWatchedRecord
import kotlin.test.Test
import kotlin.test.assertEquals

class ResolveSeriesCompletionsTest {
    private val show = WatchingContentRef("series", "show")

    @Test
    fun mergesPlaybackAndManualCompletionsInFirstSeenOrder() {
        val second = WatchingContentRef("series", "second")
        val third = WatchingContentRef("series", "third")
        val progress = listOf(
            WatchingProgressRecord(show, "show:1:5", 1, 5, 200L),
            WatchingProgressRecord(second, "second:2:3", 2, 3, 150L, isCompleted = true),
            WatchingProgressRecord(show, "show:1:4", 1, 4, 100L, isCompleted = true),
        )
        val manual = listOf(
            WatchingWatchedRecord(third, 1, 2, 120L),
            WatchingWatchedRecord(show, 1, 3, 180L),
        )

        val furthest = resolveSeriesCompletions(progress, manual)
        assertEquals(listOf(show, second, third), furthest.keys.toList())
        assertEquals(WatchingCompletedEpisode(1, 4, 100L), furthest[show])
        assertEquals(WatchingCompletedEpisode(2, 3, 150L), furthest[second])
        assertEquals(WatchingCompletedEpisode(1, 2, 120L), furthest[third])

        val recent = resolveSeriesCompletions(progress, manual, preferFurthestEpisode = false)
        assertEquals(WatchingCompletedEpisode(1, 3, 180L), recent[show])
    }

    @Test
    fun malformedProviderIdsCannotSeedNextUpFromProgress() {
        val invalid = WatchingContentRef("series", " TMDB: ")
        val progress = listOf(
            WatchingProgressRecord(invalid, "invalid", 1, 9, 100L, isCompleted = true),
            WatchingProgressRecord(show, "show:1:2", 1, 2, 180L),
        )

        assertEquals(emptyMap(), resolveSeriesCompletions(progress, emptyList()))
        val manual = listOf(WatchingWatchedRecord(invalid, 1, 3, 50L))
        assertEquals(
            mapOf(invalid to WatchingCompletedEpisode(1, 3, 50L)),
            resolveSeriesCompletions(progress, manual),
        )
    }
}
