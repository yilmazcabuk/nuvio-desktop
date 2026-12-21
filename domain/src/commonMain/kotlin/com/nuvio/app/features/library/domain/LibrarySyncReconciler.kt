package com.nuvio.app.features.library.domain

interface LibraryRecord {
    val id: String
    val type: String
}

fun libraryItemKey(id: String, type: String): String =
    "${type.trim().lowercase()}:${id.trim()}"

data class LibraryDeltaEvent<T : LibraryRecord>(
    val eventId: Long,
    val operation: String,
    val item: T,
)

data class LibrarySnapshotReconciliation<T : LibraryRecord>(
    val itemsByKey: MutableMap<String, T>,
    val preservedLocalItems: Boolean,
)

data class LibraryDeltaReconciliation<T : LibraryRecord>(
    val itemsByKey: MutableMap<String, T>,
    val changed: Boolean,
    val cursorEventId: Long,
)

/** Local edits take priority until their upload succeeds. The pending queues stay with the caller. */
fun <T : LibraryRecord> reconcileLibrarySnapshot(
    serverItems: Collection<T>,
    localItemsByKey: Map<String, T>,
    pendingUpsertKeys: Set<String>,
    pendingDeleteKeys: Set<String>,
): LibrarySnapshotReconciliation<T> {
    val items = serverItems.associateByTo(mutableMapOf()) { libraryItemKey(it.id, it.type) }
    pendingDeleteKeys.forEach(items::remove)
    pendingUpsertKeys.forEach { key ->
        localItemsByKey[key]?.let { item -> items[key] = item }
    }
    return LibrarySnapshotReconciliation(
        itemsByKey = items,
        preservedLocalItems = pendingUpsertKeys.isNotEmpty() || pendingDeleteKeys.isNotEmpty(),
    )
}

fun <T : LibraryRecord> reconcileLibraryDelta(
    events: Collection<LibraryDeltaEvent<T>>,
    currentItemsByKey: Map<String, T>,
    pendingUpsertKeys: Set<String>,
    pendingDeleteKeys: Set<String>,
    currentCursorEventId: Long,
): LibraryDeltaReconciliation<T> {
    val items = currentItemsByKey.toMutableMap()
    var cursor = currentCursorEventId
    for (event in events.sortedBy { it.eventId }) {
        // Even a superseded or unrecognized event has been consumed.
        cursor = maxOf(cursor, event.eventId)
        val key = libraryItemKey(event.item.id, event.item.type)
        if (key in pendingUpsertKeys || key in pendingDeleteKeys) continue
        when (event.operation.trim().lowercase()) {
            "upsert" -> items[key] = event.item
            "delete" -> items.remove(key)
        }
    }
    return LibraryDeltaReconciliation(
        itemsByKey = items,
        changed = items != currentItemsByKey,
        cursorEventId = cursor,
    )
}
