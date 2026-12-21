package com.nuvio.app.features.trailer

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeMark
import kotlin.time.TimeSource

class ResolveTrailer(
    private val clock: TimeSource,
    private val extract: suspend (String) -> TrailerPlaybackSource?,
    private val cacheHit: (ageMs: Long) -> Unit = {},
) {
    private data class Entry(val source: TrailerPlaybackSource, val cachedAt: TimeMark)

    private val cache = mutableMapOf<String, Entry>()
    private val mutex = Mutex()

    suspend operator fun invoke(url: String): TrailerPlaybackSource? {
        if (url.isBlank()) return null
        val hit = mutex.withLock {
            cache.entries.removeAll { it.value.cachedAt.elapsedNow() >= 10.minutes }
            cache[url]
        }
        if (hit != null) {
            cacheHit(hit.cachedAt.elapsedNow().inWholeMilliseconds)
            return hit.source
        }
        val source = extract(url) ?: return null
        mutex.withLock { cache[url] = Entry(source, clock.markNow()) }
        return source
    }
}
