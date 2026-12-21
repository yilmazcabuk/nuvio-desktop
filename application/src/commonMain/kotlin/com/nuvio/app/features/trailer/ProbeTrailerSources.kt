package com.nuvio.app.features.trailer

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Blocking HTTP probes run on the caller's IO dispatcher. Do not wait for slower calls to close. */
suspend fun firstReachableTrailer(
    candidates: List<String>,
    timeoutMs: Long,
    reachable: (String) -> Boolean,
): String? {
    if (candidates.size <= 1) return candidates.firstOrNull()?.takeIf(reachable)
    val result = CompletableDeferred<String>()
    val probes = CoroutineScope(currentCoroutineContext().minusKey(Job))
    return try {
        for (url in candidates) {
            probes.launch { if (reachable(url)) result.complete(url) }
        }
        withTimeoutOrNull(timeoutMs) { result.await() }
    } finally {
        probes.cancel()
    }
}

/** The native mobile transport prefers the first working host in server order. */
suspend fun probeTrailerInOrder(
    candidates: List<String>,
    timeoutMs: Long,
    reachable: suspend (String) -> Boolean,
): String = coroutineScope {
    val probes = candidates.map { url -> async { url.takeIf { reachable(it) } } }
    withTimeoutOrNull(timeoutMs) { probes.awaitAll().firstOrNull { !it.isNullOrBlank() } }
        ?: candidates.first()
}
