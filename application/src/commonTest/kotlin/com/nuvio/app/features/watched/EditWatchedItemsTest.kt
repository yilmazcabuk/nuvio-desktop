package com.nuvio.app.features.watched

import com.nuvio.app.core.sync.TransitionTestLock
import com.nuvio.app.features.tracking.WatchProgressSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EditWatchedItemsTest {
    @Test
    fun playbackAndExplicitChangesHaveDifferentMirroringAndEventSemantics() {
        val pushes = mutableListOf<WatchedTrackerHistorySync>()
        val events = mutableListOf<Boolean>()
        val item = WatchedItem("tt1", "movie", "Film", markedAtEpochMs = 0L)
        val edits = EditWatchedItems(
            itemsStore = WatchedItemsStore(TransitionTestLock),
            sourceForEdit = { WatchProgressSource.NUVIO_SYNC },
            providerExtraWatchedKeys = mutableMapOf(),
            nowMs = { 1000L },
            restoreNextUp = {},
            hasListeners = { true },
            emit = { items, marked -> if (items.isNotEmpty()) events += marked },
            changed = {},
            pushMarks = { _, mode, _ -> pushes += mode },
            pushDeletion = { _, _ -> },
        )
        edits.markWatchedFromPlaybackCompletion(item)
        assertTrue(edits.isWatched(item.id, item.type))
        edits.toggleWatched(item)
        assertFalse(edits.isWatched(item.id, item.type))
        edits.toggleWatched(item)
        edits.unmarkWatchedLocally(listOf(item))
        assertEquals(listOf(false, true), events)
        assertEquals(listOf(WatchedTrackerHistorySync.Skip, WatchedTrackerHistorySync.Mirror), pushes)
    }
}
