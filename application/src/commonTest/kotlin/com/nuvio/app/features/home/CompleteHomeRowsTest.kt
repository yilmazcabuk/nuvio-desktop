package com.nuvio.app.features.home

import com.nuvio.app.features.catalog.CatalogPage
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CompleteHomeRowsTest {
    private val movie = MetaPreview("id", "movie", "Movie")

    @Test
    fun pageRequestsUseRawOffsetsAndRemainingCapacity() = runTest {
        val requests = mutableListOf<Pair<Int, Int>>()
        val continuation = DesktopRowContinuation(10, 10, 1)
        val result = loadRemainingDesktopRow(continuation, 62) { skip, limit ->
            requests.add(skip to limit)
            if (skip == 10) CatalogPage(listOf(movie), 5, 15)
            else CatalogPage(listOf(movie, movie.copy(id = "other")), 2, null)
        }
        assertEquals(listOf(10 to 2, 15 to 1), requests)
        assertEquals(7, result.rawItemCount)
        assertEquals(2, result.items.size)
        assertNull(result.nextSkip)
    }

    @Test
    fun heroSkipsFailedSourcesAndDeduplicatesTitles() = runTest {
        val items = loadCollectionHero(listOf("one", "two", "three"), "same") {
            if (it == "two") error("offline")
            listOf(movie)
        }
        assertEquals(listOf(movie), items)
    }
}
