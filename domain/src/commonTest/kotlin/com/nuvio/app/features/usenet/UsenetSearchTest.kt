package com.nuvio.app.features.usenet

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UsenetSearchTest {
    private data class Indexer(
        override val name: String,
        override val priority: Int,
        override val enabled: Boolean = true,
    ) : UsenetSearchIndexer

    @Test fun priorityFallbackKeepsEqualPrioritiesTogetherInConfiguredOrder() {
        val last = Indexer("A", 3)
        val first = Indexer("B", 1)
        val second = Indexer("C", 1)
        val indexers = listOf(last, first, Indexer("disabled", 2, enabled = false), second)
        assertEquals(listOf(listOf(first, second), listOf(last)), indexers.searchTiers(fallback = true))
        assertEquals(listOf(listOf(last, first, second)), indexers.searchTiers(fallback = false))
    }

    @Test fun rankingPreviewMatchesNamesIgnoringCaseAndKeepsLowestPriorityNumber() {
        val indexers = listOf(Indexer("A", 3), Indexer("a", 2), Indexer("B", 2, enabled = false))
        assertEquals(mapOf("a" to 2, "b" to 2), indexers.previewPriorities())
    }

    @Test fun failedReleasesSortLastEvenIfPreviouslyAvailable() {
        assertEquals(2, usenetOutcomeRank(failed = true, available = true, availableFirst = true))
        assertEquals(1, usenetOutcomeRank(failed = false, available = false, availableFirst = true))
        assertEquals(1, usenetOutcomeRank(failed = false, available = true, availableFirst = false))
        assertEquals(0, usenetOutcomeRank(failed = false, available = true, availableFirst = true))
    }

    @Test fun onlyMovieIsCountedAsMovieAndUnclassifiedEventsStayUnclassified() {
        assertEquals(ContentKind.MOVIE, contentKindOf("MOVIE"))
        assertEquals(ContentKind.SHOW, contentKindOf("anime"))
        assertNull(contentKindOf(" "))
        assertNull(contentKindOf(null))
    }
}
