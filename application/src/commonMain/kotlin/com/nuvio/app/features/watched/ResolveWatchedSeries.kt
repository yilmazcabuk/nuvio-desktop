package com.nuvio.app.features.watched

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Isolate individual metadata failures while preserving the candidate order and cancellation. */
suspend fun <T : Any> resolveWatchedSeries(
    contentIds: Set<String>,
    load: suspend (String) -> T?,
    evaluate: (T) -> Pair<String, Boolean>,
): List<Pair<String, Boolean>?> = coroutineScope {
    val permits = Semaphore(2)
    contentIds.map { id ->
        async {
            permits.withPermit {
                val series = try {
                    load(id)
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Throwable) {
                    null
                }
                series?.let(evaluate)
            }
        }
    }.awaitAll()
}
