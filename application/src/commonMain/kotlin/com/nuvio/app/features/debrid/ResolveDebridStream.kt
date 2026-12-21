package com.nuvio.app.features.debrid

import com.nuvio.app.features.streams.StreamClientResolve
import com.nuvio.app.features.streams.StreamDebridCacheState
import com.nuvio.app.features.streams.StreamItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

open class ResolveDebridStream(
    private val scope: CoroutineScope,
    private val epochMs: () -> Long,
    private val snapshot: () -> DebridSettings,
    private val providerAvailable: (String) -> Boolean,
    private val resolveClient: suspend (String, StreamItem, String, Int?, Int?) -> DirectDebridResolveResult,
    private val isCached: suspend (DebridServiceCredential, String) -> Boolean?,
    private val resolveTorrent: suspend (StreamItem, StreamClientResolve, String, String, Int?, Int?) -> DirectDebridResolveResult,
) {
    private val mutex = Mutex()
    private val resolvedCache = mutableMapOf<String, CachedDirectDebridResolve>()
    private val inFlightResolves = mutableMapOf<String, Deferred<DirectDebridResolveResult>>()

    /** [forceRefresh] drops the in-memory resolved link first, so a new one is requested from the provider. */
    suspend fun resolve(
        stream: StreamItem,
        season: Int?,
        episode: Int?,
        forceRefresh: Boolean = false,
    ): DirectDebridResolveResult {
        if (!shouldResolveToPlayableStream(stream)) {
            return DirectDebridResolveResult.Stale
        }
        val cacheKey = stream.debridResolveCacheKey(season, episode, snapshot())
        if (cacheKey == null) {
            return resolveUncached(stream, season, episode)
        }
        if (forceRefresh) {
            mutex.withLock { resolvedCache.remove(cacheKey) }
        }
        getCachedResult(cacheKey)?.let {
            return it
        }

        var ownsResolve = false
        val newResolve = scope.async(start = CoroutineStart.LAZY) {
            resolveUncached(stream, season, episode)
        }
        val activeResolve = mutex.withLock {
            getCachedResultLocked(cacheKey)?.let { cached ->
                return@withLock null to cached
            }
            val existing = inFlightResolves[cacheKey]
            if (existing != null) {
                existing to null
            } else {
                inFlightResolves[cacheKey] = newResolve
                ownsResolve = true
                newResolve to null
            }
        }
        activeResolve.second?.let {
            newResolve.cancel()
            return it
        }
        val deferred = activeResolve.first ?: return DirectDebridResolveResult.Error
        if (!ownsResolve) newResolve.cancel()
        if (ownsResolve) deferred.start()

        return try {
            val result = deferred.await()
            if (ownsResolve && result is DirectDebridResolveResult.Success) {
                mutex.withLock {
                    resolvedCache[cacheKey] = CachedDirectDebridResolve(
                        result = result,
                        cachedAtMs = epochMs(),
                    )
                }
            }
            result
        } finally {
            if (ownsResolve) {
                mutex.withLock {
                    if (inFlightResolves[cacheKey] === deferred) {
                        inFlightResolves.remove(cacheKey)
                    }
                }
            }
        }
    }

    suspend fun cachedPlayableStream(stream: StreamItem, season: Int?, episode: Int?): StreamItem? {
        if (!shouldResolveToPlayableStream(stream)) return null
        val cacheKey = stream.debridResolveCacheKey(season, episode, snapshot()) ?: return null
        return getCachedResult(cacheKey)
            ?.let { result -> stream.withResolvedDebridUrl(result) }
    }

    private suspend fun getCachedResult(cacheKey: String): DirectDebridResolveResult.Success? =
        mutex.withLock { getCachedResultLocked(cacheKey) }

    private fun getCachedResultLocked(cacheKey: String): DirectDebridResolveResult.Success? {
        val cached = resolvedCache[cacheKey] ?: return null
        val age = epochMs() - cached.cachedAtMs
        return if (age in 0..DEBRID_RESOLVE_CACHE_TTL_MS) {
            cached.result
        } else {
            resolvedCache.remove(cacheKey)
            null
        }
    }

    fun shouldResolveToPlayableStream(stream: StreamItem): Boolean {
        val settings = snapshot()
        if (!settings.canResolvePlayableLinks) return false
        if (stream.needsLocalDebridResolve) {
            return stream.isInstalledAddonStream && localTorrentResolveCredential(settings) != null
        }
        if (!stream.isInstalledAddonStream || !stream.isDirectDebridStream || stream.playableDirectUrl != null) {
            return false
        }
        val providerId = DebridProviders.byId(stream.clientResolve?.service)?.id ?: return false
        return providerId == settings.activeResolverProviderId &&
            settings.apiKeyFor(providerId).isNotBlank() &&
            providerAvailable(providerId)
    }

    private suspend fun resolveUncached(stream: StreamItem, season: Int?, episode: Int?): DirectDebridResolveResult {
        if (stream.needsLocalDebridResolve) {
            return resolveLocal(stream, season, episode)
        }
        val providerId = DebridProviders.byId(stream.clientResolve?.service)?.id
            ?: return DirectDebridResolveResult.Error
        val settings = snapshot()
        if (providerId != settings.activeResolverProviderId) {
            return DirectDebridResolveResult.Stale
        }
        val apiKey = settings
            .apiKeyFor(providerId)
            .trim()
            .takeIf { it.isNotBlank() }
            ?: return DirectDebridResolveResult.MissingApiKey
        return resolveClient(providerId, stream, apiKey, season, episode)
    }

    private suspend fun resolveLocal(stream: StreamItem, season: Int?, episode: Int?): DirectDebridResolveResult {
        val account = localTorrentResolveCredential(snapshot()) ?: return DirectDebridResolveResult.MissingApiKey
        val apiKey = account.apiKey.trim()

        val hash = stream.infoHash?.trim()?.lowercase()
        if (stream.debridCacheStatus?.state == StreamDebridCacheState.NOT_CACHED) {
            return DirectDebridResolveResult.NotCached
        }
        if (
            !hash.isNullOrBlank() &&
            stream.debridCacheStatus?.state != StreamDebridCacheState.CACHED &&
            account.provider.supports(DebridProviderCapability.LocalTorrentCacheCheck)
        ) {
            when (isCached(account, hash)) {
                false -> return DirectDebridResolveResult.NotCached
                true, null -> Unit
            }
        }

        val magnet = DebridMagnetBuilder.fromStream(stream)
            ?: return DirectDebridResolveResult.Stale
        val resolve = stream.toResolveMetadata(season, episode, account.provider.id)

        return resolveTorrent(stream, resolve, apiKey, magnet, season, episode)
    }

    suspend fun resolveToPlayableStream(
        stream: StreamItem,
        season: Int?,
        episode: Int?,
        forceRefresh: Boolean = false,
    ): DirectDebridPlayableResult {
        if (!shouldResolveToPlayableStream(stream)) {
            return DirectDebridPlayableResult.Success(stream)
        }
        return when (val result = resolve(stream, season, episode, forceRefresh)) {
            is DirectDebridResolveResult.Success -> DirectDebridPlayableResult.Success(stream.withResolvedDebridUrl(result))
            DirectDebridResolveResult.MissingApiKey -> DirectDebridPlayableResult.MissingApiKey
            DirectDebridResolveResult.NotCached -> DirectDebridPlayableResult.NotCached
            DirectDebridResolveResult.Stale -> DirectDebridPlayableResult.Stale
            DirectDebridResolveResult.Error -> DirectDebridPlayableResult.Error
        }
    }
}

private const val DEBRID_RESOLVE_CACHE_TTL_MS = 15L * 60L * 1000L

private data class CachedDirectDebridResolve(
    val result: DirectDebridResolveResult.Success,
    val cachedAtMs: Long,
)
