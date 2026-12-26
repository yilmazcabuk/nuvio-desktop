package com.nuvio.app.features.home.components

import com.nuvio.app.core.ui.NuvioPosterShape
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.home.PosterShape
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class DesktopPosterPrefetchTest {
    @Test
    fun directionReversesAtTheFirstVisibleItemAndClampsToTheCatalog() {
        assertEquals(listOf(8, 9), posterPrefetchIndices(4, 7, 10, false, 6).toList())
        assertEquals(listOf(3, 2, 1, 0), posterPrefetchIndices(4, 7, 10, true, 6).toList())
        assertEquals(listOf(1, 0), posterPrefetchIndices(4, 7, 2, true, 6).toList())
        assertEquals(emptyList(), posterPrefetchIndices(0, 9, 10, false, 6).toList())
        assertEquals(listOf(0, 1), posterPrefetchIndices(0, -1, 4, false, 2).toList())
    }

    @Test
    fun displayAndPrefetchSelectMatchingArtwork() {
        val item = MetaPreview(
            "a", "movie", "Title", poster = "poster", rawPosterUrl = "original",
            landscapePoster = "wide", banner = "banner", posterShape = PosterShape.Square,
        )
        assertEquals(ShelfArtwork("poster", "original", NuvioPosterShape.Square, false), item.shelfArtwork(false, true))
        assertEquals(ShelfArtwork("wide", "banner", NuvioPosterShape.Landscape, false), item.shelfArtwork(true, false))
        assertEquals(ShelfArtwork("banner", "original", NuvioPosterShape.Landscape, true), item.shelfArtwork(true, true))
    }

    @Test
    fun sharingBoundsConcurrencyAndCancelsOnlyWhenTheLastOwnerLeaves() = runTest {
        val started = mutableListOf<Int>()
        val cancelled = mutableListOf<Int>()
        val queue = PosterPrefetchQueue<Int>(this, concurrency = 2) { id ->
            started.add(id)
            try {
                awaitCancellation()
            } finally {
                cancelled.add(id)
            }
        }
        queue.update("home", listOf(1, 2, 3), 0L)
        queue.update("shelf", listOf(2, 4), 0L)
        runCurrent()
        assertEquals(listOf(1, 2), started)
        queue.update("home", emptyList(), 0L)
        runCurrent()
        assertEquals(listOf(1), cancelled)
        assertEquals(listOf(1, 2, 4), started)
        queue.update("shelf", emptyList(), 0L)
        advanceUntilIdle()
        assertEquals(setOf(1, 2, 4), cancelled.toSet())
    }

    @Test
    fun rapidScrollingDropsStaleWorkAndRetriesOnlyFailedRequests() = runTest {
        val started = mutableListOf<Int>()
        val queue = PosterPrefetchQueue<Int>(this, limit = 2) { id ->
            started.add(id)
            id != 3
        }
        queue.update("catalog", listOf(1, 2), 40L)
        runCurrent()
        queue.update("catalog", listOf(2, 3, 4), 40L)
        advanceUntilIdle()
        assertEquals(listOf(2, 3), started)
        queue.update("catalog", listOf(2, 3, 4), 40L)
        advanceUntilIdle()
        assertEquals(listOf(2, 3, 3), started)
    }
}
