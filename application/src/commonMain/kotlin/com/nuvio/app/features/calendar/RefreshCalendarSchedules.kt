package com.nuvio.app.features.calendar

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

const val CALENDAR_FETCH_CONCURRENCY = 3
const val CALENDAR_FETCH_BATCH_SIZE = 6

/** Commit each batch in target order. Stop before fetching another batch for an obsolete profile. */
class RefreshCalendarSchedules<R>(private val fetch: suspend (CalendarTarget) -> R) {
    private val permits = Semaphore(CALENDAR_FETCH_CONCURRENCY)

    suspend fun run(
        targets: List<CalendarTarget>,
        isCurrent: suspend () -> Boolean,
        saveBatch: suspend (List<Pair<CalendarTarget, R>>) -> Unit,
    ): Boolean {
        for (batch in targets.chunked(CALENDAR_FETCH_BATCH_SIZE)) {
            if (!isCurrent()) return false
            val results = coroutineScope {
                batch.map { target -> async { permits.withPermit { target to fetch(target) } } }.awaitAll()
            }
            saveBatch(results)
        }
        return true
    }
}
