package com.nuvio.app.features.watched

import com.nuvio.app.features.tracking.TrackingProviderId
import com.nuvio.app.features.tracking.TrackingWatchedProvider
import com.nuvio.app.features.tracking.WatchProgressSource
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WriteWatchedHistoryTest {
    private class Tracker(
        override val providerId: TrackingProviderId,
        val fail: Boolean = false,
    ) : TrackingWatchedProvider {
        val calls = mutableListOf<String>()
        override suspend fun pull(profileId: Int, pageSize: Int) = emptyList<WatchedItem>()
        override suspend fun push(profileId: Int, items: Collection<WatchedItem>) {
            calls += "push ${items.single().id}"
            if (fail) error("offline")
        }
        override suspend fun delete(profileId: Int, items: Collection<WatchedItem>) {
            calls += "delete ${items.single().id}"
        }
    }

    @Test
    fun partialPushRecordsOnlySuccessesAndKeepsNativeServerItemsSeparate() = runTest {
        val nuvio = Tracker(TrackingProviderId.TRAKT, fail = true)
        val first = Tracker(TrackingProviderId.TRAKT, fail = true)
        val next = Tracker(TrackingProviderId.SIMKL)
        val native = mutableListOf<Boolean>()
        val failures = mutableListOf<TrackingProviderId?>()
        val writes = WriteWatchedHistory(
            nuvio = { nuvio },
            trackers = { listOf(first, next) },
            isServerItem = { it.id == "server" },
            markServer = { items, played ->
                assertEquals("server", items.single().id)
                native += played
            },
            onFailure = { provider, _ -> failures += provider },
        )
        val items = listOf("server", "tt1").map { WatchedItem(it, "movie", it, markedAtEpochMs = 10) }
        val outcome = writes.push(2, items, WatchedTrackerHistorySync.Mirror, WatchProgressSource.NUVIO_SYNC)
        assertEquals(WatchedPushOutcome(false, setOf(TrackingProviderId.SIMKL)), outcome)
        assertEquals(listOf(null, TrackingProviderId.TRAKT), failures)
        writes.delete(2, items, WatchProgressSource.SIMKL)
        assertEquals(listOf(true, false), native)
        assertEquals(listOf("push tt1", "delete tt1"), next.calls)
        assertEquals(listOf("push tt1"), nuvio.calls)
        writes.push(2, items, WatchedTrackerHistorySync.Skip, WatchProgressSource.SIMKL)
        assertTrue(native.size == 2 && next.calls.size == 2)
    }
}
