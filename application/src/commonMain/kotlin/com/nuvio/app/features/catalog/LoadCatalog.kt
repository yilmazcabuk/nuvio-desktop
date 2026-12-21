package com.nuvio.app.features.catalog

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Concurrent readers share a fetch. Cancelling one reader leaves the others active. */
class LoadCatalog<T>(
    private val scope: CoroutineScope,
    private val fetch: suspend (url: String, forceRefresh: Boolean) -> T,
) {
    private data class Request(val url: String, val forceRefresh: Boolean)

    private val mutex = Mutex()
    private val inflight = mutableMapOf<Request, CompletableDeferred<T>>()

    suspend operator fun invoke(url: String, forceRefresh: Boolean): T {
        val request = Request(url, forceRefresh)
        val result = mutex.withLock {
            inflight[request] ?: CompletableDeferred<T>().also { result ->
                inflight[request] = result
                scope.launch {
                    try {
                        result.complete(fetch(url, forceRefresh))
                    } catch (error: Throwable) {
                        result.completeExceptionally(error)
                    } finally {
                        mutex.withLock { inflight.remove(request) }
                    }
                }
            }
        }
        return result.await()
    }
}
