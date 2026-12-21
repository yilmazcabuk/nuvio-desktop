package com.nuvio.app.features.watched

import kotlin.test.Test
import kotlin.test.assertEquals

class WatchedHistoryTest {
    private data class Mark(override val markedAtEpochMs: Long) : WatchedRecord<Mark> {
        override val id = "tmdb:42"
        override val type = "series"
        override val season = 1
        override val episode = 2
        override fun normalizedMarkedAt() = copy(markedAtEpochMs = normalizeWatchedMarkedAtEpochMs(markedAtEpochMs))
    }

    @Test
    fun olderRemoteHistoryCannotAcknowledgeANewerDirtyMark() {
        val key = watchedItemKey("series", "tmdb:42", 1, 2)
        val dirty = setOf(key)
        val merged = mergeWatchedSnapshot(listOf(Mark(100L)), listOf(Mark(200L)), dirty)
        assertEquals(Mark(200L), merged.items[key])
        assertEquals(dirty, merged.dirtyKeys)
        assertEquals(dirty, acknowledgeSuccessfulWatchedPush(merged.items, dirty, listOf(Mark(150L))))
        assertEquals(emptySet(), acknowledgeSuccessfulWatchedPush(merged.items, dirty, listOf(Mark(200L))))
    }

    @Test
    fun siblingExpansionKeepsNamespacedIdsAndExcludesAmbiguousMatches() {
        val siblings = mapOf("tmdb:42" to setOf("tmdb:42", "__ambiguous__tt", "mal:1"))
        assertEquals(setOf("series:mal:1:-1:-1"), expandedSiblingKeys(setOf("series:tmdb:42:-1:-1"), siblings))
    }
}
