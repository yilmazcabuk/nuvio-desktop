package com.nuvio.app.features.library.application

import com.nuvio.app.features.library.domain.LibraryDeltaEvent
import com.nuvio.app.features.library.domain.LibraryRecord
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PullLibraryChangesTest {
    @Test
    fun bootstrapReplaysEditsMadeDuringSnapshotDownload() = runTest {
        val remote = Remote()
        val applied = mutableListOf<String>()
        remote.pullLibraryChanges(
            profileId = 3,
            initialCursor = null,
            isActive = { true },
            applySnapshot = { items, cursor ->
                applied += items.single().id
                cursor
            },
            applyDelta = { events ->
                applied += events.single().item.id
                events.single().eventId
            },
        )

        assertEquals(listOf("cursor", "snapshot", "delta:7"), remote.calls)
        assertEquals(listOf("existing", "new"), applied)
    }

    @Test
    fun initializedProfileSkipsSnapshotAndRejectsDeltaAfterProfileChange() = runTest {
        val remote = Remote()
        remote.pullLibraryChanges(
            profileId = 3,
            initialCursor = 0L,
            isActive = { remote.calls.isEmpty() },
            applySnapshot = { _, _ -> error("Already initialized") },
            applyDelta = { error("Profile changed during download") },
        )

        assertEquals(listOf("delta:0"), remote.calls)
    }

    @Test
    fun rejectedSnapshotStopsBeforeDelta() = runTest {
        val remote = Remote()
        remote.pullLibraryChanges(
            profileId = 3,
            initialCursor = null,
            isActive = { true },
            applySnapshot = { _, _ -> null },
            applyDelta = { error("Snapshot rejected") },
        )

        assertEquals(listOf("cursor", "snapshot"), remote.calls)
    }

    @Test
    fun staleCursorCannotLoop() = runTest {
        assertFailsWith<IllegalStateException> {
            Remote().pullLibraryChanges(
                profileId = 3,
                initialCursor = 7L,
                isActive = { true },
                applySnapshot = { _, _ -> error("Already initialized") },
                applyDelta = { 7L },
            )
        }
    }

    private data class Record(override val id: String, override val type: String = "movie") : LibraryRecord

    private class Remote : LibrarySyncPort<Record, String> {
        val calls = mutableListOf<String>()

        override suspend fun getDeltaCursor(profileId: Int): Long {
            calls += "cursor"
            return 7L
        }

        override suspend fun pullSnapshot(profileId: Int, pageSize: Int): List<Record> {
            calls += "snapshot"
            return listOf(Record("existing"))
        }

        override suspend fun pullDelta(
            profileId: Int,
            sinceEventId: Long,
            limit: Int,
        ): List<LibraryDeltaEvent<Record>> {
            calls += "delta:$sinceEventId"
            return listOf(LibraryDeltaEvent(8L, "upsert", Record("new")))
        }

        override suspend fun pushItems(profileId: Int, items: Collection<Record>) = error("Unexpected push")

        override suspend fun deleteItems(profileId: Int, keys: Collection<String>) = error("Unexpected delete")
    }
}
