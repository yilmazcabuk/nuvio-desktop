package com.nuvio.app.features.trakt

import com.nuvio.app.features.watchprogress.WatchProgressEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TraktPendingProgressTest {
    @Test
    fun keepsPlaybackUntilRemoteConfirmationOrExpiry() {
        var now = 100_000L
        val pending = TraktPendingProgress { now }
        val local = WatchProgressEntry(
            contentType = "movie", parentMetaId = "tt1", parentMetaType = "movie", videoId = "tt1",
            title = "Movie", lastPositionMs = 50_000, durationMs = 100_000, lastUpdatedEpochMs = now,
        )
        pending.put(local)
        pending.reconcile(listOf(local.copy(lastUpdatedEpochMs = now - 60_001)))
        assertEquals(listOf(local), pending.project(emptyList()))
        pending.reconcile(listOf(local.copy(lastPositionMs = 51_000)))
        assertTrue(pending.project(emptyList()).isEmpty())
        pending.put(local)
        now += 180_000
        assertTrue(pending.project(emptyList()).isEmpty())
    }
}
