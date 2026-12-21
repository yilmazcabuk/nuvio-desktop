package com.nuvio.app.features.watchprogress

import com.nuvio.app.core.sync.TransitionTestLock
import com.nuvio.app.features.details.MetaDetails
import com.nuvio.app.features.tracking.WatchProgressSource
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class ResolveProgressMetadataTest {
    private val raw = WatchProgressEntry(
        contentType = "movie", parentMetaId = "tt1", parentMetaType = "movie",
        videoId = "tt1", title = "tt1", lastPositionMs = 30_000, durationMs = 120_000,
        lastUpdatedEpochMs = 1,
    )

    @Test
    fun retriesWithBackoffAndOnlyPersistsCurrentLocalRows() = runTest {
        val delays = mutableListOf<Long>()
        var requests = 0
        var entry = raw
        var saves = 0
        var publications = 0
        val resolver = ResolveProgressMetadata(
            TransitionTestLock,
            fetch = {
                if (++requests < 3) error("temporary")
                MetaDetails(id = "tt1", type = "movie", name = "Movie")
            },
            waitForRetry = { delays += it },
        )
        suspend fun resolve(active: Boolean) = resolver.resolve(
            source = WatchProgressSource.NUVIO_SYNC,
            needsResolution = mapOf(raw.metadataKey() to listOf(raw)),
            isCurrent = { active },
            overlay = ProviderProgressMetadataOverlay(TransitionTestLock),
            localEntry = { entry },
            upsertLocalEntry = { entry = it },
            publish = { publications++ },
            persist = { saves++ },
        )
        resolve(true)
        assertEquals(listOf(750L, 1500L), delays)
        assertEquals("Movie", entry.title)
        entry = raw
        resolve(false)
        assertEquals(raw, entry)
        assertEquals(1, saves)
        assertEquals(1, publications)
    }
}
