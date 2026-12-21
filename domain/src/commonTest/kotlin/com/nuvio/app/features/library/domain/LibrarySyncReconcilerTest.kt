package com.nuvio.app.features.library.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LibrarySyncReconcilerTest {

    @Test
    fun `empty snapshot removes cached items without queuing an upload`() {
        val localItem = Record(id = "local", savedAtEpochMs = 1L)

        val result = reconcileLibrarySnapshot(
            serverItems = emptyList(),
            localItemsByKey = mapOf(libraryItemKey(localItem.id, localItem.type) to localItem),
            pendingUpsertKeys = emptySet(),
            pendingDeleteKeys = emptySet(),
        )

        assertTrue(result.itemsByKey.isEmpty())
        assertFalse(result.preservedLocalItems)
    }

    @Test
    fun `snapshot merges pending upserts and deletes over remote state`() {
        val localUpsert = Record(id = "changed", savedAtEpochMs = 30L)
        val remoteChanged = Record(id = "changed", savedAtEpochMs = 10L)
        val remoteKept = Record(id = "kept", savedAtEpochMs = 20L)
        val remoteDeleted = Record(id = "deleted", savedAtEpochMs = 15L)

        val result = reconcileLibrarySnapshot(
            serverItems = listOf(remoteChanged, remoteKept, remoteDeleted),
            localItemsByKey = mapOf(libraryItemKey(localUpsert.id, localUpsert.type) to localUpsert),
            pendingUpsertKeys = setOf(libraryItemKey(localUpsert.id, localUpsert.type)),
            pendingDeleteKeys = setOf(libraryItemKey(remoteDeleted.id, remoteDeleted.type)),
        )

        assertEquals(
            setOf("changed", "kept"),
            result.itemsByKey.values.mapTo(mutableSetOf(), Record::id),
        )
        assertEquals(30L, result.itemsByKey[libraryItemKey("changed", "movie")]?.savedAtEpochMs)
        assertTrue(result.preservedLocalItems)
    }

    @Test
    fun `delta applies ordered upserts and deletes and advances cursor`() {
        val existing = Record(id = "existing", savedAtEpochMs = 1L)
        val added = Record(id = "added", savedAtEpochMs = 2L)

        val result = reconcileLibraryDelta(
            events = listOf(
                LibraryDeltaEvent(eventId = 6L, operation = "delete", item = existing),
                LibraryDeltaEvent(eventId = 7L, operation = "upsert", item = added),
            ),
            currentItemsByKey = mapOf(libraryItemKey(existing.id, existing.type) to existing),
            pendingUpsertKeys = emptySet(),
            pendingDeleteKeys = emptySet(),
            currentCursorEventId = 5L,
        )

        assertEquals(listOf("added"), result.itemsByKey.values.map(Record::id))
        assertEquals(7L, result.cursorEventId)
        assertTrue(result.changed)
    }

    @Test
    fun `delta preserves pending local mutations while advancing cursor`() {
        val localUpsert = Record(id = "local", savedAtEpochMs = 20L)
        val remoteUpsert = Record(id = "deleted-locally", savedAtEpochMs = 30L)

        val result = reconcileLibraryDelta(
            events = listOf(
                LibraryDeltaEvent(eventId = 11L, operation = "delete", item = localUpsert),
                LibraryDeltaEvent(eventId = 12L, operation = "upsert", item = remoteUpsert),
            ),
            currentItemsByKey = mapOf(
                libraryItemKey(localUpsert.id, localUpsert.type) to localUpsert,
            ),
            pendingUpsertKeys = setOf(libraryItemKey(localUpsert.id, localUpsert.type)),
            pendingDeleteKeys = setOf(libraryItemKey(remoteUpsert.id, remoteUpsert.type)),
            currentCursorEventId = 10L,
        )

        assertEquals(listOf("local"), result.itemsByKey.values.map(Record::id))
        assertEquals(12L, result.cursorEventId)
        assertFalse(result.changed)
    }

    @Test
    fun outOfOrderEventsUseNormalizedKeysAndNeverRewindTheCursor() {
        val record = Record(" ID ", 1L, " Movie ")
        val result = reconcileLibraryDelta(
            events = listOf(
                LibraryDeltaEvent(9L, " DELETE ", record),
                LibraryDeltaEvent(7L, "upsert", record.copy(id = "ID", type = "movie")),
                LibraryDeltaEvent(10L, "unrecognized", record),
            ),
            currentItemsByKey = emptyMap(),
            pendingUpsertKeys = emptySet(),
            pendingDeleteKeys = emptySet(),
            currentCursorEventId = 12L,
        )

        assertFalse(result.changed)
        assertTrue(result.itemsByKey.isEmpty())
        assertEquals(12L, result.cursorEventId)
    }

    private data class Record(
        override val id: String,
        val savedAtEpochMs: Long,
        override val type: String = "movie",
    ) : LibraryRecord
}
