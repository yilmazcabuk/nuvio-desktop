package com.nuvio.app.features.details

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LoadEpisodeRatingsTest {
    @Test
    fun concurrentLookupsShareARatingUntilExpirationOrReset() = runTest {
        var clock = 0L
        var requests = 0
        val response = CompletableDeferred<List<ExternalEpisodeRating>>()
        val ratings = LoadEpisodeRatings(this, { clock }) {
            requests++
            response.await()
        }
        assertTrue(ratings(null, -1, emptyList()).isEmpty())
        val first = async { ratings("tt123:1:1", 5, emptyList()) }
        val second = async { ratings("tt123", 5, emptyList()) }
        testScheduler.runCurrent()
        assertEquals(1, requests)
        response.complete(listOf(ExternalEpisodeRating(1, 1, null, 9.0)))
        assertEquals(mapOf((1 to 1) to 9.0), first.await())
        assertEquals(first.await(), second.await())
        clock += 29 * 60_000L
        ratings("tt123", 5, emptyList())
        assertEquals(1, requests)
        clock += 60_000L
        ratings("tt123", 5, emptyList())
        assertEquals(2, requests)
        ratings.clearCache()
        ratings("tt123", 5, emptyList())
        assertEquals(3, requests)
    }
}
