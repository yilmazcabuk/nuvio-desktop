package com.nuvio.app.features.p2p

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class TorrentStatsTest {
    private val stats = P2pAggregateStats(
        peers = 5, seeds = 2, downloadSpeed = 20L, uploadSpeed = 8L,
        payloadDownloaded = 100L, diskUsed = 80L, diskProtected = 15L, diskReclaimed = 20L,
    )

    @Test fun resetCountersCannotProduceNegativeDeltas() {
        val streaming = stats.streaming("local", 120L, null)
        assertEquals(0L, streaming.downloadedBytes)
        assertEquals(5, streaming.peers)
        assertEquals(2, streaming.seeds)
        assertEquals(P2pCacheClearResult(0L, 80L, 15L), stats.clearedSince(stats.copy(diskReclaimed = 60L)))
    }

    @Test fun busyCacheCannotBeCleared() {
        assertFailsWith<IllegalStateException> { requireIdleP2pCache(P2pStreamingState.Connecting(), false) }
        assertFailsWith<IllegalStateException> { requireIdleP2pCache(stats.streaming("local", 0L, null), false) }
        assertFailsWith<IllegalStateException> { requireIdleP2pCache(P2pStreamingState.Idle, true) }
        requireIdleP2pCache(P2pStreamingState.Error("failed"), false)
    }

    @Test fun onlyAnUnsolicitedEventForTheCurrentRouteCanFailPlayback() {
        assertNull(unexpectedStreamStopError(1, "id", "id", "stopped", "fallback"))
        assertNull(unexpectedStreamStopError(0, "old", "id", "stopped", "fallback"))
        assertNull(unexpectedTorrentError(0, null, null, "busy", "fallback"))
        assertEquals(P2pStreamingState.Error("fallback"), unexpectedStreamStopError(0, "id", "id", " ", "fallback"))
        assertEquals(P2pStreamingState.Error("busy"), unexpectedTorrentError(0, "id", "id", " busy ", "fallback"))
    }
}
