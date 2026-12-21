package com.nuvio.app.features.watched

import com.nuvio.app.features.watching.sync.WatchedDeltaEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WatchedDeltaTest {
    @Test
    fun protectsPendingMarksUntilAnEquallyRecentRemoteChangeArrives() {
        val event = WatchedDeltaEvent(1, "upsert", "show", "series", "Title", 1, 2, 10)
        val key = watchedItemKey("series", "show", 1, 2)
        val items = mutableMapOf(key to WatchedItem("show", "series", "Local", season = 1, episode = 2, markedAtEpochMs = 20))
        val dirty = mutableSetOf(key)
        val summary = applyWatchedDeltaEvents(items, dirty, listOf(event, event.copy(operation = "delete")))
        assertEquals(2, summary.preservedDirtyCount)
        assertEquals("Local", items.getValue(key).name)
        applyWatchedDeltaEvents(items, dirty, listOf(event.copy(watchedAt = 20)))
        assertTrue(dirty.isEmpty())
        assertEquals("Title", items.getValue(key).name)
        applyWatchedDeltaEvents(items, dirty, listOf(event.copy(operation = "DELETE", contentType = "anime")))
        assertTrue(items.isEmpty())
    }
}
