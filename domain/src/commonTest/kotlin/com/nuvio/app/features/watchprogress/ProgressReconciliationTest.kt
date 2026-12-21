package com.nuvio.app.features.watchprogress

import com.nuvio.app.features.watching.sync.ProgressDeltaEvent
import com.nuvio.app.features.watching.sync.ProgressSyncRecord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ProgressReconciliationTest {
    @Test
    fun `optimistic update reuses exact opaque key before a fresher playback alias`() {
        val exactPlayback = entry(
            videoId = "provider-video-a",
            progressKey = "remote-exact-key",
            lastUpdatedEpochMs = 10L,
        )
        val otherPlayback = exactPlayback.copy(
            videoId = "provider-video-b",
            progressKey = "remote-other-key",
            lastUpdatedEpochMs = 20L,
        )
        val candidate = exactPlayback.copy(
            progressKey = null,
            lastUpdatedEpochMs = 30L,
        )

        val resolved = listOf(otherPlayback, exactPlayback).resolveIdentityForUpsert(candidate)

        assertEquals("remote-exact-key", resolved.progressKey)
    }

    @Test
    fun `snapshot keeps distinct keys that share a playback video id`() {
        val merged = mergeWatchProgressEntriesPreservingUnsynced(
            serverEntries = listOf(
                record(contentId = "show-a", progressKey = "opaque-a", lastWatched = 10L),
                record(contentId = "show-b", progressKey = "opaque-b", lastWatched = 20L),
            ),
            localEntries = emptyList(),
            dirtyProgressKeys = emptySet(),
        )

        assertEquals(setOf("opaque-a", "opaque-b"), merged.keys)
        assertEquals(2, merged.values.count { it.videoId == "shared-video" })
    }

    @Test
    fun `snapshot same-key winner is newest and independent of input order`() {
        val older = record(
            contentId = "show",
            progressKey = "opaque",
            videoId = "older-video",
            lastWatched = 10L,
            position = 100L,
        )
        val newer = older.copy(
            videoId = "newer-video",
            lastWatched = 20L,
            position = 200L,
        )

        val forward = mergeSnapshot(listOf(older, newer)).getValue("opaque")
        val reversed = mergeSnapshot(listOf(newer, older)).getValue("opaque")

        assertEquals("newer-video", forward.videoId)
        assertEquals(forward, reversed)
    }

    @Test
    fun `snapshot preserves unsynced local position when timestamps tie`() {
        val merged = mergeWatchProgressEntriesPreservingUnsynced(
            serverEntries = listOf(
                record(
                    contentId = "show",
                    progressKey = "opaque",
                    lastWatched = 100L,
                    position = 100L,
                ),
            ),
            localEntries = listOf(
                entry(
                    progressKey = "opaque",
                    lastUpdatedEpochMs = 100L,
                    lastPositionMs = 200L,
                ),
            ),
            dirtyProgressKeys = setOf("opaque"),
        )

        assertEquals(200L, merged.getValue("opaque").lastPositionMs)
    }

    @Test
    fun `delta upsert with equal timestamp and higher position wins`() {
        val current = entry(
            progressKey = "opaque",
            lastUpdatedEpochMs = 100L,
            lastPositionMs = 100L,
        )
        val event = deltaEvent(
            operation = "upsert",
            progressKey = "opaque",
            lastWatched = 100L,
            position = 200L,
        )

        val decision = decideWatchProgressDeltaEvent(
            current = current,
            event = event,
            isLocalDirty = false,
        )

        assertEquals(WatchProgressDeltaDecisionType.UPSERT, decision.type)
        assertEquals(200L, decision.updatedEntry?.lastPositionMs)
    }

    @Test
    fun `delta delete preserves a local update made during the pull`() {
        val decision = decideWatchProgressDeltaEvent(
            current = entry(progressKey = "opaque", lastUpdatedEpochMs = 300L),
            event = ProgressDeltaEvent(
                eventId = 1L,
                operation = "delete",
                progressKey = "opaque",
            ),
            isLocalDirty = true,
        )

        assertEquals(WatchProgressDeltaDecisionType.PRESERVE_LOCAL, decision.type)
    }

    @Test
    fun `delta delete removes a clean remote-loaded entry even without a push watermark`() {
        val decision = decideWatchProgressDeltaEvent(
            current = entry(progressKey = "opaque", lastUpdatedEpochMs = 100L),
            event = ProgressDeltaEvent(
                eventId = 1L,
                operation = "delete",
                progressKey = "opaque",
            ),
            isLocalDirty = false,
        )

        assertEquals(WatchProgressDeltaDecisionType.DELETE, decision.type)
    }

    @Test
    fun `causally newer clean delta applies an authoritative rewind`() {
        val decision = decideWatchProgressDeltaEvent(
            current = entry(
                progressKey = "opaque",
                lastUpdatedEpochMs = 200L,
                lastPositionMs = 800L,
            ),
            event = deltaEvent(
                operation = "upsert",
                progressKey = "opaque",
                lastWatched = 100L,
                position = 100L,
            ),
            isLocalDirty = false,
        )

        assertEquals(WatchProgressDeltaDecisionType.UPSERT, decision.type)
        assertEquals(100L, decision.updatedEntry?.lastPositionMs)
        assertTrue(decision.clearsDirtyProgress)
    }

    @Test
    fun `authoritative snapshot drops a clean cached row when watermark is zero`() {
        val merged = mergeWatchProgressEntriesPreservingUnsynced(
            serverEntries = emptyList(),
            localEntries = listOf(entry(progressKey = "opaque")),
            dirtyProgressKeys = emptySet(),
        )

        assertTrue(merged.isEmpty())
    }

    @Test
    fun `snapshot migrates dirty legacy identity to sole opaque server key`() {
        val merged = mergeWatchProgressEntriesPreservingUnsynced(
            serverEntries = listOf(
                record(
                    contentId = "show",
                    progressKey = "server/opaque",
                    lastWatched = 10L,
                ),
            ),
            localEntries = listOf(
                entry(
                    parentMetaId = "show",
                    progressKey = "show_s1e2",
                    lastUpdatedEpochMs = 20L,
                ),
            ),
            dirtyProgressKeys = setOf("show_s1e2"),
        )

        assertEquals(setOf("server/opaque"), merged.keys)
        assertEquals(20L, merged.getValue("server/opaque").lastUpdatedEpochMs)
    }

    private fun mergeSnapshot(records: List<ProgressSyncRecord>): Map<String, WatchProgressEntry> =
        mergeWatchProgressEntriesPreservingUnsynced(
            serverEntries = records,
            localEntries = emptyList(),
            dirtyProgressKeys = emptySet(),
        )

    private fun record(
        contentId: String,
        progressKey: String,
        videoId: String = "shared-video",
        lastWatched: Long,
        position: Long = 100L,
    ): ProgressSyncRecord =
        ProgressSyncRecord(
            contentId = contentId,
            contentType = "series",
            videoId = videoId,
            season = 1,
            episode = 2,
            position = position,
            duration = 1_000L,
            lastWatched = lastWatched,
            progressKey = progressKey,
        )

    private fun deltaEvent(
        operation: String,
        progressKey: String,
        lastWatched: Long = 100L,
        position: Long = 100L,
    ): ProgressDeltaEvent =
        ProgressDeltaEvent(
            eventId = 1L,
            operation = operation,
            progressKey = progressKey,
            contentId = "show",
            contentType = "series",
            videoId = "show:1:2",
            season = 1,
            episode = 2,
            position = position,
            duration = 1_000L,
            lastWatched = lastWatched,
        )

    private fun entry(
        parentMetaId: String = "show",
        videoId: String = "show:1:2",
        progressKey: String? = null,
        lastUpdatedEpochMs: Long = 10L,
        lastPositionMs: Long = 100L,
    ): WatchProgressEntry =
        WatchProgressEntry(
            contentType = "series",
            parentMetaId = parentMetaId,
            parentMetaType = "series",
            videoId = videoId,
            title = "Show",
            seasonNumber = 1,
            episodeNumber = 2,
            lastPositionMs = lastPositionMs,
            durationMs = 1_000L,
            lastUpdatedEpochMs = lastUpdatedEpochMs,
            progressKey = progressKey,
        )
}
