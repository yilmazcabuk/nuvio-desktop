package com.nuvio.app.features.library.application

import com.nuvio.app.features.library.domain.LibraryDeltaEvent
import com.nuvio.app.features.library.domain.LibraryRecord

/**
 * A null cursor requires a snapshot. Read its starting cursor first so edits made during the
 * snapshot download are replayed by the delta pass. A null result from either apply step stops
 * the pull when the local profile can no longer accept the data.
 */
suspend fun <T : LibraryRecord> LibrarySyncPort<T, *>.pullLibraryChanges(
    profileId: Int,
    initialCursor: Long?,
    isActive: () -> Boolean,
    applySnapshot: (items: List<T>, cursor: Long) -> Long?,
    applyDelta: (events: List<LibraryDeltaEvent<T>>) -> Long?,
) {
    val cursor = initialCursor ?: run {
        val beforeSnapshot = getDeltaCursor(profileId)
        val items = pullSnapshot(profileId, librarySnapshotPageSize)
        if (!isActive()) return
        applySnapshot(items, beforeSnapshot) ?: return
    }
    consumeCursorPages(
        initialCursor = cursor,
        pageSize = libraryDeltaPageSize,
        fetchPage = { since, limit ->
            if (isActive()) pullDelta(profileId, since, limit) else emptyList()
        },
        applyPage = { events, _ ->
            if (isActive()) applyDelta(events) else null
        },
    )
}
