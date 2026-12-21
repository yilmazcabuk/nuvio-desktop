package com.nuvio.app.features.streams

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class PrepareStreamForAutoPlayTest {
    private val provider = object : StreamPreparationPort<String, String> {
        override suspend fun prepareUsenet(stream: String): String = error("unavailable")
        override suspend fun prepareServer(stream: String): String = throw CancellationException("route left")
        override suspend fun resolveDebrid(stream: String) = PreparedStream.Failed("stale", stale = true)
    }

    @Test
    fun staleDebridListRefreshesOnlyAfterTheLastCandidate() = runTest {
        val events = mutableListOf<String>()
        val prepare = PrepareStreamForAutoPlay(provider, { it == "first" }, { events += "reload" })
        for (name in listOf("first", "last")) {
            assertNull(prepare(name, StreamPreparation.DEBRID, { throw it }, { events += it }))
            if (name == "first") assertEquals(emptyList(), events)
        }
        assertEquals(listOf("stale", "reload"), events)
    }

    @Test
    fun failedReleaseSkipsAndCancellationLeavesTheNextCandidateUntouched() = runTest {
        val skipped = mutableListOf<String>()
        val prepare = PrepareStreamForAutoPlay(provider, { skipped.add(it) }, { error("unexpected reload") })
        assertEquals("direct", prepare("direct", StreamPreparation.DIRECT, { throw it }, { error(it) }))
        assertNull(prepare("release", StreamPreparation.USENET, { throw it }, { error(it) }))
        assertFailsWith<CancellationException> {
            prepare("server", StreamPreparation.SERVER, { throw it }, { error(it) })
        }
        assertEquals(listOf("release"), skipped)
    }
}
