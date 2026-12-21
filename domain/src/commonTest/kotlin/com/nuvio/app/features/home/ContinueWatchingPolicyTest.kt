package com.nuvio.app.features.home

import com.nuvio.app.features.watchprogress.ContinueWatchingItem
import com.nuvio.app.features.watchprogress.ContinueWatchingSortMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class ContinueWatchingPolicyTest {
    private val item = ContinueWatchingItem(
        parentMetaId = "show",
        parentMetaType = "series",
        videoId = "episode",
        title = "show",
        subtitle = "",
        imageUrl = null,
        resumePositionMs = 10,
        durationMs = 100,
        progressFraction = 0.1f,
    )

    @Test
    fun metadataFallbackKeepsFreshPlaybackIdentityUnlessRestoringProgress() {
        val cached = item.copy(videoId = "old", title = "The Show", poster = "url")
        assertFalse(hasUsableHomeNextUpMetadata(item))
        val merged = classifyHomeNextUpCandidateMetadata(item, cached, emptySet())
        assertEquals(HomeNextUpCandidateMetadataOutcome.Ready, merged.outcome)
        assertEquals("episode", merged.item.videoId)
        assertEquals("old", item.withFallbackMetadata(cached, preserveFallbackPlaybackIdentity = true).videoId)
        assertEquals(
            HomeNextUpCandidateMetadataOutcome.Dismissed,
            classifyHomeNextUpCandidateMetadata(item, cached, setOf("show")).outcome,
        )
    }

    @Test
    fun inProgressWinsTiesAndNearCompletedItemsAreHidden() {
        val candidates = listOf(
            HomeContinueWatchingCandidate(10, item.copy(isNextUp = true), false),
            HomeContinueWatchingCandidate(10, item, true),
            HomeContinueWatchingCandidate(11, item.copy(parentMetaId = "other", progressFraction = 0.999f), true),
        )
        assertEquals(listOf(item), orderContinueWatching(candidates, ContinueWatchingSortMode.DEFAULT) { true })
    }

    @Test
    fun upcomingIsSortedByReleaseTimeAndUnknownDatesStayInTheMainRow() {
        val later = item.copy(isNextUp = true, released = "300")
        val sooner = item.copy(isNextUp = true, released = "120")
        val unknown = item.copy(isNextUp = true)
        val rows = separateUpcoming(
            listOf(later, unknown, sooner, item), ContinueWatchingSortMode.SPLIT_UPCOMING, 100,
        ) { it?.toLongOrNull() }
        assertEquals(listOf(unknown, item), rows.first)
        assertEquals(listOf(sooner, later), rows.second)
    }
}
