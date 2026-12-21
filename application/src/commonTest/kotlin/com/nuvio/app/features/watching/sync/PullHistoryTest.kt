package com.nuvio.app.features.watching.sync

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class PullHistoryTest {
    private data class Event(override val eventId: Long) : HistoryDelta

    private class Source : HistoryDeltaSource<Event> {
        val calls = mutableListOf<String>()
        var active = true
        var failure: Throwable? = null

        override suspend fun getDeltaCursor(profileId: Int): Long {
            calls += "cursor"
            failure?.let { throw it }
            return 14L
        }

        override suspend fun pullDelta(profileId: Int, sinceEventId: Long, limit: Int): List<Event> {
            calls += "delta $sinceEventId"
            failure?.let { throw it }
            return if (sinceEventId == 0L) List(limit) { Event(it + 1L) } else listOf(Event(925))
        }

        suspend fun pull(
            cursor: Long? = null,
            fallback: ((Throwable) -> Unit)? = null,
            snapshot: () -> Unit = {},
        ) = pullHistory(
            profileId = 5,
            initialCursor = cursor,
            isActive = { active },
            applySnapshot = { reset ->
                calls += "snapshot $reset"
                snapshot()
                true
            },
            applyChanges = { page -> calls += "apply ${page.size}"; page.size == 1 },
            updateCursor = { id, _ -> calls += "commit $id" },
            onDeltaFallback = fallback,
        )
    }

    @Test
    fun cursorPrecedesSnapshotAndOnlyActiveProfileCanCommit() = runTest {
        val source = Source()
        assertEquals(HistoryPull.Snapshot, source.pull())
        assertEquals(listOf("cursor", "snapshot false", "commit 14"), source.calls)
        source.calls.clear()
        assertNull(source.pull { source.active = false })
        assertEquals(listOf("cursor", "snapshot false"), source.calls)
    }

    @Test
    fun replayAdvancesByEventIdEvenIfFirstPageDidNotChangeLocalRows() = runTest {
        val source = Source()
        assertEquals(HistoryPull.Changes(true, true), source.pull(cursor = 0))
        assertEquals(listOf("delta 0", "apply 900", "commit 900", "delta 900", "apply 1", "commit 925"), source.calls)
    }

    @Test
    fun failedCursorResetsStateAndOnlyProgressFallsBackAfterDeltaFailure() = runTest {
        val source = Source()
        source.failure = IllegalStateException("offline")
        source.pull()
        assertFailsWith<IllegalStateException> { source.pull(cursor = 3) }
        source.pull(cursor = 3, fallback = { source.calls += "fallback" })
        assertEquals(
            listOf("cursor", "snapshot true", "delta 3", "delta 3", "fallback", "snapshot true"),
            source.calls,
        )
    }

    @Test
    fun cancellationDoesNotTriggerFallback() = runTest {
        val source = Source()
        source.failure = CancellationException()
        assertFailsWith<CancellationException> { source.pull() }
        assertFailsWith<CancellationException> { source.pull(cursor = 2, fallback = { error("fallback") }) }
        assertEquals(listOf("cursor", "delta 2"), source.calls)
    }
}
