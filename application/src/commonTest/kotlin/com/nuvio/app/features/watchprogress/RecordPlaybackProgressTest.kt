package com.nuvio.app.features.watchprogress

import com.nuvio.app.core.sync.TransitionTestLock
import com.nuvio.app.features.player.PlayerPlaybackSnapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RecordPlaybackProgressTest {
    private val session = WatchProgressPlaybackSession(1, "movie", "tt1", "movie", "tt1", "Film")
    private val events = mutableListOf<String>()
    private val local = LocalProgress(TransitionTestLock)
    private val writes = RecordPlaybackProgress(
        provider = { null },
        nowMs = { 1000L },
        isActive = { it == 1 },
        currentEntries = local::localEntriesSnapshot,
        storedIdentity = { _, entry -> entry },
        saveStored = { id, entry -> entry.also { events += "stored $id" } },
        remoteWrites = RemoteProgressWriteDeduplicator(TransitionTestLock),
        restoreNextUp = { error("unexpected series") },
        clear = { _, _ -> events += "clear" },
        updateLocal = { entry ->
            local.upsertLocalEntry(entry)
            local.markProgressDirty(entry)
        },
        publishAndPersist = { events += "publish" },
        enrichIfNeeded = {},
        push = { _, id -> events += "push $id" },
        recordHistory = { _, sync -> events += "history $sync" },
    )

    @Test
    fun callbackAfterProfileSwitchOnlyWritesToOriginalProfile() {
        val snapshot = PlayerPlaybackSnapshot(durationMs = 180_000, positionMs = 60_000)
        repeat(2) { writes.record(session.copy(profileId = 2), snapshot, true) }
        assertEquals(listOf("stored 2", "push 2"), events)
        assertEquals(0, local.localEntryCount())
    }

    @Test
    fun completionWithoutDurationClearsProgressAndRecordsHistory() {
        writes.record(session, PlayerPlaybackSnapshot(isEnded = true), true)
        assertEquals(listOf("clear", "history true"), events)
    }

    @Test
    fun staleAcknowledgementCannotClearANewerWrite() {
        writes.record(session, PlayerPlaybackSnapshot(durationMs = 180_000, positionMs = 60_000), true)
        val entry = local.localEntriesSnapshot().single()
        assertFalse(local.acknowledgeCurrentProfilePush(listOf(entry.copy(lastUpdatedEpochMs = 999))))
        assertTrue(local.isDirty(entry.resolvedProgressKey()))
        assertTrue(local.acknowledgeCurrentProfilePush(listOf(entry)))
        assertFalse(local.isDirty(entry.resolvedProgressKey()))
    }
}
