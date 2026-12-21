package com.nuvio.app.features.calendar

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

data class CalendarScope(val profileId: Int, val account: Boolean)

class SyncCalendar(
    private val currentScope: suspend () -> CalendarScope,
    private val targets: suspend () -> List<CalendarTarget>,
    private val ensureLoaded: suspend (Int) -> CalendarSnapshot,
    private val save: suspend (Int, CalendarSnapshot) -> Unit,
    private val pull: suspend (Int, String?) -> List<CalendarRemoteSeries>,
    private val push: suspend (Int, List<CalendarSeries>) -> Unit,
    private val refreshSchedules: RefreshCalendarSchedules<EpisodeScheduleResult>,
    private val releaseTime: (String) -> Long?,
    private val nowMs: () -> Long,
    private val onRefreshing: () -> Unit,
    private val onSyncFailure: suspend (String, Exception) -> Unit,
) {
    companion object {
        const val SOURCE_WAIT_MS = 15_000L
    }

    suspend fun refresh(only: Set<String>?) {
        val current = withTimeoutOrNull(SOURCE_WAIT_MS) { currentScope() } ?: return
        var snapshot = ensureLoaded(current.profileId)
        if (only != null) {
            val scoped = withTimeoutOrNull(SOURCE_WAIT_MS) { targets() }
                ?.filter { it.contentId in only }
                ?: return
            val byId = snapshot.series.associateBy { it.contentId }
            val nowMs = nowMs()
            if (scoped.none { isCalendarDue(byId[it.contentId], snapshot.retries[it.contentId]?.retryAt, nowMs) }) return
        }
        onRefreshing()
        if (current.account) snapshot = pullRemote(current, snapshot)

        val tracked = withTimeoutOrNull(SOURCE_WAIT_MS) { targets() } ?: return
        val startedAt = nowMs()
        val byId = snapshot.series.associateBy { it.contentId }
        val due = tracked.filter { target ->
            (only == null || target.contentId in only) &&
                isCalendarDue(byId[target.contentId], snapshot.retries[target.contentId]?.retryAt, startedAt)
        }

        val completed = refreshSchedules.run(
            targets = due,
            isCurrent = { currentScope() == current },
            saveBatch = { results ->
                snapshot = snapshot.withResults(results, nowMs(), releaseTime)
                save(current.profileId, snapshot)
            },
        )
        if (!completed) return

        if (current.account && snapshot.pending.isNotEmpty()) snapshot = pushPending(current, snapshot)
        val trackedIds = tracked.mapTo(HashSet()) { it.contentId }
        save(current.profileId, snapshot.pruned(trackedIds, nowMs()))
    }

    private suspend fun pullRemote(current: CalendarScope, snapshot: CalendarSnapshot): CalendarSnapshot {
        val rows = try {
            pull(current.profileId, calendarPullSince(snapshot.cursor))
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            onSyncFailure("pull", error)
            return snapshot
        }
        val merged = snapshot.withRemote(rows)
        save(current.profileId, merged)
        return merged
    }

    private suspend fun pushPending(current: CalendarScope, snapshot: CalendarSnapshot): CalendarSnapshot {
        val rows = snapshot.series.filter { it.contentId in snapshot.pending }
        return try {
            push(current.profileId, rows)
            snapshot.copy(pending = emptySet()).also { save(current.profileId, it) }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            onSyncFailure("push", error)
            snapshot
        }
    }
}
