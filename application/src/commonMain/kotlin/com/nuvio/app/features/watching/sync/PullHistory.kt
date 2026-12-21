package com.nuvio.app.features.watching.sync

import kotlinx.coroutines.CancellationException

interface HistoryDeltaSource<E : HistoryDelta> {
    suspend fun getDeltaCursor(profileId: Int): Long? = null

    suspend fun pullDelta(
        profileId: Int,
        sinceEventId: Long,
        limit: Int,
    ): List<E> = emptyList()
}

sealed interface HistoryPull {
    data object Snapshot : HistoryPull
    data class Changes(val changed: Boolean, val cursorAdvanced: Boolean) : HistoryPull
}

/**
 * The cursor must precede a snapshot so that later changes survive the snapshot download.
 * History and progress both defer replay until the next pull. A missing cursor keeps snapshot
 * mode enabled. Only progress allows an unavailable delta API to fall back to a full pull.
 * Null means a newer profile, source, or operation superseded this one.
 */
suspend fun <E : HistoryDelta> HistoryDeltaSource<E>.pullHistory(
    profileId: Int,
    initialCursor: Long?,
    isActive: () -> Boolean,
    applySnapshot: suspend (resetCursor: Boolean) -> Boolean,
    applyChanges: (List<E>) -> Boolean,
    updateCursor: (cursor: Long, afterSnapshot: Boolean) -> Unit,
    onCursorFailure: (Throwable) -> Unit = {},
    onDeltaFallback: ((Throwable) -> Unit)? = null,
): HistoryPull? {
    if (!isActive()) return null
    if (initialCursor == null) {
        val before = try {
            getDeltaCursor(profileId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            onCursorFailure(error)
            null
        }
        if (!isActive() || !applySnapshot(before == null) || !isActive()) return null
        if (before != null) updateCursor(before, true)
        return HistoryPull.Snapshot
    }

    var cursor: Long = initialCursor
    var changed = false
    while (true) {
        val events = try {
            pullDelta(profileId, cursor, HistoryPageSize)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            if (onDeltaFallback == null) throw error
            onDeltaFallback(error)
            if (!isActive() || !applySnapshot(true)) return null
            return HistoryPull.Snapshot
        }
        if (!isActive()) return null
        if (events.isEmpty()) break
        changed = applyChanges(events) || changed
        val previous = cursor
        cursor = maxOf(cursor, events.maxOf { it.eventId })
        updateCursor(cursor, false)
        if (events.size < HistoryPageSize || cursor == previous) break
    }
    if (!isActive()) return null
    return HistoryPull.Changes(changed, cursor > initialCursor)
}

const val HistoryPageSize = 900
