package com.nuvio.app.features.servers

import com.nuvio.app.features.tracking.TrackingExternalIds
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class ServerWorkflowsTest {
    private val ids = TrackingExternalIds(imdb = "tt123")
    private val query = ServerTitleQuery(ids, name = null, year = null)

    @Test
    fun incompleteLookupNeedsIndexButAnEmptySearchDoesNot() = runTest {
        val entries = listOf(ServerIndexEntry("a", ids))
        val libraries = listOf("first", "second")
        assertNull(findServerTitles(libraries, query) { if (it == "first") entries else null })
        assertEquals(emptyList(), findServerTitles(libraries, query) { emptyList() })
        assertEquals(listOf("a"), findServerTitles(libraries, query) { entries })
    }

    @Test
    fun indexingStopsAtKnownTotalOnAnExactPageBoundary() = runTest {
        val offsets = mutableListOf<Int>()
        val index = loadServerIndex { offset, limit ->
            offsets += offset
            check(offset < limit * 2)
            ServerPage(List(limit) { ServerIndexEntry((offset + it).toString(), ids) }, limit * 2)
        }
        assertEquals(listOf(0, index.size / 2), offsets)
        assertEquals((index.size - 1).toString(), index.last().itemId)
    }

    @Test
    fun preflightCanFailTransientlyAndRetryOnlyOnceAfterRejection() = runTest {
        val calls = mutableListOf<String>()
        val failure = assertFailsWith<ServerException> {
            callWithRenewal("old", true, renew = { _, cause ->
                if (cause == null) throw ServerException(ServerFailure.UNREACHABLE)
                "new"
            }) { session ->
                calls += session
                throw ServerException(ServerFailure.AUTH_REQUIRED)
            }
        }
        assertEquals(ServerFailure.AUTH_REQUIRED, failure.failure)
        assertEquals(listOf("old", "new"), calls)
    }
}
