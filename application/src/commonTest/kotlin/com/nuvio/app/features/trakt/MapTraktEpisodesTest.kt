package com.nuvio.app.features.trakt

import com.nuvio.app.features.details.MetaVideo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.TestTimeSource

class MapTraktEpisodesTest {
    @Test
    fun cancelledFetchReleasesOtherCallersAndAllowsRetry() = runTest {
        val started = CompletableDeferred<Unit>()
        var requests = 0
        val mapping = MapTraktEpisodes(
            fetchVideos = { _, _ ->
                if (++requests == 1) {
                    started.complete(Unit)
                    awaitCancellation()
                }
                listOf(MetaVideo("tt123:1:1", "Pilot", season = 1, episode = 1))
            },
            fetchSeasons = { null },
            clock = TestTimeSource(),
        )

        val owner = async { mapping.getAddonEpisodes("tt123", "series") }
        started.await()
        val waiter = async(start = CoroutineStart.UNDISPATCHED) { mapping.getAddonEpisodes("tt123", "series") }
        owner.cancelAndJoin()
        assertTrue(waiter.await().isEmpty())
        repeat(2) { assertEquals("Pilot", mapping.getAddonEpisodes("tt123", "series").single().title) }
        assertEquals(2, requests)
    }

    @Test
    fun missingAuthorizationDoesNotLeaveAnUnfinishedRequest() = runTest {
        var attempts = 0
        val gate = CompletableDeferred<Unit>()
        val mapping = MapTraktEpisodes(
            fetchVideos = { _, _ -> emptyList() },
            fetchSeasons = {
                attempts++
                gate.await()
                null
            },
            clock = TestTimeSource(),
        )
        val owner = async { mapping.prefetchEpisodes(listOf("tt1234567")) }
        val waiter = async { mapping.prefetchEpisodes(listOf("tt1234567")) }
        testScheduler.runCurrent()
        gate.complete(Unit)
        owner.await()
        waiter.await()
        assertEquals(1, attempts)
        mapping.prefetchEpisodes(listOf("tt1234567"))
        assertEquals(2, attempts)
    }
}
