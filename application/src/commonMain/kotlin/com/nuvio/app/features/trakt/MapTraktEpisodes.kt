package com.nuvio.app.features.trakt

import com.nuvio.app.features.details.MetaVideo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlin.time.TimeSource

/**
 * Handles episode number remapping between addon metadata (which may use multi-season
 * numbering for anime) and Trakt (which often uses absolute/single-season numbering).
 *
 * Example: An addon lists "Attack on Titan" as S1E1–S1E25, S2E1–S2E12, etc.
 * Trakt may list it as S1E1–S1E87 (absolute numbering).
 *
 * This service detects the mismatch and provides bidirectional mapping.
 */
class MapTraktEpisodes(
    private val fetchVideos: suspend (String, String) -> List<MetaVideo>?,
    private val fetchSeasons: suspend (String) -> List<EpisodeMappingEntry>?,
    private val clock: TimeSource,
    private val report: (String) -> Unit = {},
) {
    private val titleMutex = Mutex()
    private val normalizedTitleCache = mutableMapOf<String, String>()
    private val cacheMutex = Mutex()
    private val mappingCache = mutableMapOf<String, EpisodeMappingEntry>()
    private val reverseMappingCache = mutableMapOf<String, EpisodeMappingEntry>()
    private val addonEpisodesCache = mutableMapOf<String, List<EpisodeMappingEntry>>()
    private val traktEpisodesCache = mutableMapOf<String, List<EpisodeMappingEntry>>()

    private val addonEpisodesInFlight = mutableMapOf<String, CompletableDeferred<List<EpisodeMappingEntry>>>()
    private val traktEpisodesInFlight = mutableMapOf<String, CompletableDeferred<List<EpisodeMappingEntry>>>()

    var normalizeTitleCount = 0L
    var normalizeTitleTimeNs = 0L
    var resolveAddonCalls = 0L
    var resolveAddonTimeMs = 0L
    var resolveForwardCalls = 0L
    var resolveForwardTimeMs = 0L
    var getAddonCalls = 0L
    var getAddonMisses = 0L
    var getAddonTimeMs = 0L
    var getTraktCalls = 0L
    var getTraktMisses = 0L
    var getTraktTimeMs = 0L

    fun logAndResetStats() {
        report(
            """
            [TraktMappingStats]
            - resolveAddonEpisodeMapping: ${resolveAddonCalls} calls, ${resolveAddonTimeMs}ms total
            - resolveEpisodeMapping: ${resolveForwardCalls} calls, ${resolveForwardTimeMs}ms total
            - getAddonEpisodes: ${getAddonCalls} calls (${getAddonMisses} misses), ${getAddonTimeMs}ms total
            - getTraktEpisodes: ${getTraktCalls} calls (${getTraktMisses} misses), ${getTraktTimeMs}ms total
            - normalizeEpisodeTitle: ${normalizeTitleCount} calls, ${normalizeTitleTimeNs / 1_000_000.0}ms total
            """.trimIndent()
        )
        normalizeTitleCount = 0L
        normalizeTitleTimeNs = 0L
        resolveAddonCalls = 0L
        resolveAddonTimeMs = 0L
        resolveForwardCalls = 0L
        resolveForwardTimeMs = 0L
        getAddonCalls = 0L
        getAddonMisses = 0L
        getAddonTimeMs = 0L
        getTraktCalls = 0L
        getTraktMisses = 0L
        getTraktTimeMs = 0L
    }

    /**
     * Pre-fetches both addon and Trakt episode data for [contentIds] in parallel so that
     * subsequent mapping calls hit caches. Limits concurrency to [concurrency].
     */
    suspend fun prefetchEpisodes(
        contentIds: List<String>,
        concurrency: Int = 8
    ) {
        val unique = contentIds.distinct()
        if (unique.isEmpty()) return
        val semaphore = Semaphore(concurrency)
        coroutineScope {
            unique.forEach { contentId ->
                launch {
                    semaphore.withPermit {
                        getAddonEpisodes(contentId, "series")
                    }
                }
                val showLookupId = resolveShowLookupId(contentId, null)
                if (showLookupId != null) {
                    launch {
                        semaphore.withPermit {
                            getTraktEpisodes(showLookupId)
                        }
                    }
                }
            }
        }
    }

    /**
     * Resolves the Trakt-side season/episode for a given addon season/episode.
     * Used when pushing watched status TO Trakt (forward mapping: addon → Trakt).
     *
     * Returns null if no remapping is needed (same structure) or if mapping fails.
     */
    suspend fun resolveEpisodeMapping(
        contentId: String?,
        contentType: String?,
        videoId: String?,
        season: Int?,
        episode: Int?,
        episodeTitle: String? = null,
    ): EpisodeMappingEntry? {
        val startTime = clock.markNow()
        resolveForwardCalls++
        try {
            val key = cacheKey(contentId, contentType, videoId, season, episode) ?: return null
            cacheMutex.withLock {
                mappingCache[key]?.let { return it }
            }

            val requestedSeason = season ?: return null
            val requestedEpisode = episode ?: return null
            val resolvedContentId = contentId?.takeIf { it.isNotBlank() } ?: return null
            val resolvedContentType = contentType?.takeIf { it.isNotBlank() } ?: return null

            val addonEpisodes = getAddonEpisodes(resolvedContentId, resolvedContentType)
            if (addonEpisodes.isEmpty()) return null

            val showLookupId = resolveShowLookupId(contentId = resolvedContentId, videoId = videoId) ?: return null
            val traktEpisodes = getTraktEpisodes(showLookupId)
            if (traktEpisodes.isEmpty()) return null

            if (hasSameSeasonStructure(addonEpisodes, traktEpisodes)) {
                return null
            }

            val mapped = remapEpisodeByTitleOrIndex(
                requestedSeason = requestedSeason,
                requestedEpisode = requestedEpisode,
                requestedVideoId = videoId,
                requestedTitle = episodeTitle,
                addonEpisodes = addonEpisodes,
                traktEpisodes = traktEpisodes,
            ) ?: return null

            cacheMutex.withLock {
                mappingCache[key] = mapped
            }
            return mapped
        } finally {
            resolveForwardTimeMs += startTime.elapsedNow().inWholeMilliseconds
        }
    }

    /**
     * Resolves the addon-side season/episode for a given Trakt season/episode.
     * Used when reading progress FROM Trakt to find the correct addon episode
     * (reverse mapping: Trakt → addon).
     *
     * Returns null if no remapping is needed or if mapping fails.
     */
    suspend fun resolveAddonEpisodeMapping(
        contentId: String?,
        contentType: String?,
        season: Int?,
        episode: Int?,
        episodeTitle: String? = null,
    ): EpisodeMappingEntry? {
        val startTime = clock.markNow()
        resolveAddonCalls++
        try {
            val requestedSeason = season ?: return null
            val requestedEpisode = episode ?: return null
            val resolvedContentId = contentId?.takeIf { it.isNotBlank() } ?: return null
            val resolvedContentType = contentType?.takeIf { it.isNotBlank() } ?: return null

            val reverseKey = reverseCacheKey(
                contentId = resolvedContentId,
                contentType = resolvedContentType,
                season = requestedSeason,
                episode = requestedEpisode,
                title = episodeTitle,
            )
            cacheMutex.withLock {
                reverseMappingCache[reverseKey]?.let { return it }
            }

            val addonEpisodes = getAddonEpisodes(resolvedContentId, resolvedContentType)
            if (addonEpisodes.isEmpty()) return null

            val showLookupId = resolveShowLookupId(contentId = resolvedContentId, videoId = null) ?: return null
            val traktEpisodes = getTraktEpisodes(showLookupId)
            if (traktEpisodes.isEmpty()) return null

            val addonHasEpisode = addonEpisodes.any {
                it.season == requestedSeason && it.episode == requestedEpisode
            }
            if (addonHasEpisode && hasSameSeasonStructure(addonEpisodes, traktEpisodes)) {
                return null
            }

            val mapped = reverseRemapEpisodeByTitleOrIndex(
                requestedSeason = requestedSeason,
                requestedEpisode = requestedEpisode,
                requestedTitle = episodeTitle,
                addonEpisodes = addonEpisodes,
                traktEpisodes = traktEpisodes,
            ) ?: return null

            cacheMutex.withLock {
                reverseMappingCache[reverseKey] = mapped
            }
            return mapped
        } finally {
            resolveAddonTimeMs += startTime.elapsedNow().inWholeMilliseconds
        }
    }

    suspend fun getCachedEpisodeMapping(
        contentId: String?,
        contentType: String?,
        videoId: String?,
        season: Int?,
        episode: Int?,
    ): EpisodeMappingEntry? {
        val key = cacheKey(contentId, contentType, videoId, season, episode) ?: return null
        return cacheMutex.withLock { mappingCache[key] }
    }

    suspend fun prefetchEpisodeMapping(
        contentId: String?,
        contentType: String?,
        videoId: String?,
        season: Int?,
        episode: Int?,
    ): EpisodeMappingEntry? {
        return resolveEpisodeMapping(contentId, contentType, videoId, season, episode)
    }

    fun clearCache() {
        mappingCache.clear()
        reverseMappingCache.clear()
        addonEpisodesCache.clear()
        traktEpisodesCache.clear()
    }

    fun hasSameSeasonStructure(
        addonEpisodes: List<EpisodeMappingEntry>,
        traktEpisodes: List<EpisodeMappingEntry>,
    ): Boolean = sameTraktSeasonStructure(addonEpisodes, traktEpisodes)

    suspend fun remapEpisodeByTitleOrIndex(
        requestedSeason: Int,
        requestedEpisode: Int,
        requestedVideoId: String?,
        requestedTitle: String?,
        addonEpisodes: List<EpisodeMappingEntry>,
        traktEpisodes: List<EpisodeMappingEntry>,
    ): EpisodeMappingEntry? {
        return remapEpisodeBetweenLists(
            requestedSeason = requestedSeason,
            requestedEpisode = requestedEpisode,
            requestedVideoId = requestedVideoId,
            requestedTitle = requestedTitle,
            sourceEpisodes = addonEpisodes,
            targetEpisodes = traktEpisodes,
            normalizeEpisodeTitle = { normalizeEpisodeTitle(it) },
        )
    }

    suspend fun reverseRemapEpisodeByTitleOrIndex(
        requestedSeason: Int,
        requestedEpisode: Int,
        requestedTitle: String?,
        addonEpisodes: List<EpisodeMappingEntry>,
        traktEpisodes: List<EpisodeMappingEntry>,
    ): EpisodeMappingEntry? {
        return remapEpisodeBetweenLists(
            requestedSeason = requestedSeason,
            requestedEpisode = requestedEpisode,
            requestedVideoId = null,
            requestedTitle = requestedTitle,
            sourceEpisodes = traktEpisodes,
            targetEpisodes = addonEpisodes,
            normalizeEpisodeTitle = { normalizeEpisodeTitle(it) },
        )
    }

    suspend fun getAddonEpisodes(
        contentId: String,
        contentType: String,
    ): List<EpisodeMappingEntry> {
        getAddonCalls++
        val cacheKey = addonEpisodesCacheKey(contentId, contentType)

        return episodes(cacheKey, addonEpisodesCache, addonEpisodesInFlight) {
            getAddonMisses++
            val start = clock.markNow()
            try {
                fetchAddonEpisodes(contentId, contentType)
            } finally {
                getAddonTimeMs += start.elapsedNow().inWholeMilliseconds
            }
        }
    }

    private suspend fun fetchAddonEpisodes(
        contentId: String,
        contentType: String,
    ): List<EpisodeMappingEntry> {
        val typeCandidates = buildList {
            val normalized = contentType.lowercase()
            if (normalized.isNotBlank()) add(normalized)
            if (normalized in listOf("series", "tv")) {
                add("series")
                add("tv")
            }
        }.distinct()
        if (typeCandidates.isEmpty()) return emptyList()

        val idCandidates = buildList {
            add(contentId)
            if (contentId.startsWith("tmdb:")) add(contentId.substringAfter(':'))
            if (contentId.startsWith("trakt:")) add(contentId.substringAfter(':'))
        }.distinct()

        for (type in typeCandidates) {
            for (candidateId in idCandidates) {
                val videos = withTimeoutOrNull(3_500L) { fetchVideos(type, candidateId) } ?: continue
                val episodes = videos.toEpisodeMappingEntries()
                if (episodes.isNotEmpty()) return episodes
            }
        }
        return emptyList()
    }

    private suspend fun getTraktEpisodes(showLookupId: String): List<EpisodeMappingEntry> {
        getTraktCalls++
        return episodes(showLookupId, traktEpisodesCache, traktEpisodesInFlight) {
            getTraktMisses++
            val start = clock.markNow()
            try {
                fetchSeasons(showLookupId)
            } finally {
                getTraktTimeMs += start.elapsedNow().inWholeMilliseconds
            }
        }
    }

    private suspend fun episodes(
        key: String,
        cache: MutableMap<String, List<EpisodeMappingEntry>>,
        pending: MutableMap<String, CompletableDeferred<List<EpisodeMappingEntry>>>,
        fetch: suspend () -> List<EpisodeMappingEntry>?,
    ): List<EpisodeMappingEntry> {
        val (result, owner) = cacheMutex.withLock {
            cache[key]?.let { return it }
            pending[key]?.let { it to false }
                ?: CompletableDeferred<List<EpisodeMappingEntry>>().also { pending[key] = it }.let { it to true }
        }
        if (!owner) return result.await()

        // Always release waiters, including when the owner is cancelled or authorization is unavailable.
        var loaded: List<EpisodeMappingEntry>? = null
        try {
            loaded = fetch()
            return loaded.orEmpty()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return emptyList()
        } finally {
            withContext(NonCancellable) {
                cacheMutex.withLock {
                    loaded?.let { cache[key] = it }
                    pending.remove(key)
                    result.complete(loaded.orEmpty())
                }
            }
        }
    }

    private fun cacheKey(
        contentId: String?,
        contentType: String?,
        videoId: String?,
        season: Int?,
        episode: Int?,
    ): String? {
        val resolvedContentId = contentId?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val resolvedContentType = contentType?.trim()?.lowercase()?.takeIf { it.isNotBlank() } ?: return null
        val resolvedSeason = season ?: return null
        val resolvedEpisode = episode ?: return null
        val resolvedVideoId = videoId?.trim().orEmpty()
        return "$resolvedContentType|$resolvedContentId|$resolvedVideoId|$resolvedSeason|$resolvedEpisode"
    }

    private fun reverseCacheKey(
        contentId: String,
        contentType: String,
        season: Int,
        episode: Int,
        title: String?,
    ): String {
        val normalizedTitle = title?.trim()?.lowercase().orEmpty()
        return "reverse|${contentType.trim().lowercase()}|${contentId.trim()}|$season|$episode|$normalizedTitle"
    }

    private fun addonEpisodesCacheKey(contentId: String, contentType: String): String {
        return "${contentType.trim().lowercase()}|${contentId.trim()}"
    }

    private suspend fun normalizeEpisodeTitle(title: String?): String {
        val startTime = clock.markNow()
        normalizeTitleCount++
        try {
            if (title == null) return ""
            return titleMutex.withLock {
                normalizedTitleCache.getOrPut(title) {
                    normalizeTraktEpisodeTitle(title)
                }
            }
        } finally {
            normalizeTitleTimeNs += startTime.elapsedNow().inWholeNanoseconds
        }
    }
}
