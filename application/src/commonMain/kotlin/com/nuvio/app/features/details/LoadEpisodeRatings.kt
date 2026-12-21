package com.nuvio.app.features.details

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.concurrent.Volatile

class LoadEpisodeRatings(
    private val scope: CoroutineScope,
    private val currentTimeMs: () -> Long,
    private val fetchEpisodeRatings: suspend (tmdbId: Int) -> List<ExternalEpisodeRating>,
) {
    private data class CacheEntry(
        val episodes: List<ExternalEpisodeRating>,
        val expiresAtMs: Long,
    )

    private class Cache {
        val mutex = Mutex()
        val entries = mutableMapOf<String, CacheEntry>()
        val inFlight = mutableMapOf<String, Deferred<List<ExternalEpisodeRating>>>()
    }

    @Volatile
    private var cache = Cache()

    suspend operator fun invoke(
        imdbId: String?,
        tmdbId: Int?,
        addonEpisodes: List<AddonEpisodeAirDate>,
    ): Map<Pair<Int, Int>, Double> = alignEpisodeRatings(
        addonEpisodes,
        getExternalEpisodes(imdbId, tmdbId),
        today = currentTimeMs() / 86_400_000L,
    )

    private suspend fun getExternalEpisodes(imdbId: String?, tmdbId: Int?): List<ExternalEpisodeRating> {
        val imdb = imdbId?.trim()?.substringBefore(':')?.takeIf { it.startsWith("tt", ignoreCase = true) }
        val tmdb = tmdbId?.takeIf { it > 0 }
        if (imdb == null && tmdb == null) return emptyList()
        val key = imdb?.let { "imdb:$it" } ?: "tmdb:$tmdb"
        val current = cache
        val deferred = current.mutex.withLock {
            val cached = current.entries[key]
            if (cached != null && cached.expiresAtMs > currentTimeMs()) return cached.episodes
            current.entries.remove(key)
            current.inFlight[key] ?: scope.async {
                try {
                    val episodes = if (tmdb == null) emptyList() else fetchEpisodeRatings(tmdb)
                    current.mutex.withLock {
                        current.entries[key] = CacheEntry(episodes, currentTimeMs() + 30L * 60L * 1_000L)
                    }
                    episodes
                } finally {
                    current.mutex.withLock { current.inFlight.remove(key) }
                }
            }.also { current.inFlight[key] = it }
        }
        return deferred.await()
    }

    fun clearCache() {
        // A late completion must not repopulate a cache cleared on profile change.
        cache = Cache()
    }
}
