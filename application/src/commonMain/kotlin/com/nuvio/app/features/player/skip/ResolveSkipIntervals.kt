package com.nuvio.app.features.player.skip

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

data class SkipSettings(
    val skipIntroEnabled: Boolean,
    val animeSkipEnabled: Boolean,
    val animeSkipClientId: String,
    val introSubmitEnabled: Boolean,
    val introDbApiKey: String,
)

data class SkipProviderIds(
    val simklId: Long,
    val type: String,
    val imdb: String?,
    val mal: String?,
    val anilist: String?,
)

data class SkipEpisodeMapping(val tvdbSeason: Int, val tvdbEpisode: Int, val animeEpisode: Int)

data class IntroSubmission(
    val imdbId: String,
    val season: Int,
    val episode: Int,
    val startSec: Double,
    val endSec: Double,
    val segmentType: String,
)

interface SkipProviders {
    val settings: SkipSettings
    val introDbConfigured: Boolean
    suspend fun movieImdb(tmdbId: Int): String?
    suspend fun resolveIds(source: String, id: String): SkipProviderIds?
    suspend fun resolveIdsForImdbEpisode(imdbId: String, season: Int, episode: Int): SkipProviderIds?
    suspend fun getEpisodeMapping(simklId: Long, type: String): List<SkipEpisodeMapping>
    suspend fun resolveEpisodeTvdb(source: String, id: String, episode: Int): Pair<Int, Int>?
    suspend fun movieIntervals(imdbId: String): List<SkipInterval>?
    suspend fun episodeIntervals(imdbId: String, season: Int, episode: Int): List<SkipInterval>
    suspend fun aniSkipIntervals(malId: String, episode: Int): List<SkipInterval>
    suspend fun animeShows(anilistId: String, clientId: String): List<String>
    suspend fun animeEpisodes(showId: String, clientId: String): List<AnimeEpisodeMarkers>
    suspend fun submitIntro(apiKey: String, submission: IntroSubmission): Boolean
    fun clearCache()
}

private const val NO_ID = "__none__"

class ResolveSkipIntervals(private val providers: SkipProviders) {
    private val cache = HashMap<String, List<SkipInterval>>()
    private val animeSkipShowIdCache = HashMap<String, String>()

    suspend fun getMovieSkipIntervals(
        contentId: String?,
        videoId: String?,
        requireSkipIntroEnabled: Boolean = true,
    ): List<SkipInterval> {
        if (!providers.introDbConfigured ||
            (requireSkipIntroEnabled && !providers.settings.skipIntroEnabled)
        ) return emptyList()
        val imdbId = resolveMovieSkipImdbId(
            contentId, videoId,
            resolveTmdb = { providers.movieImdb(it) },
            resolveAnime = { source, id -> providers.resolveIds(source, id)?.imdb },
        ) ?: return emptyList()
        val cacheKey = "movie:$imdbId"
        cache[cacheKey]?.let { return it }
        val data = providers.movieIntervals(imdbId) ?: return emptyList()
        return data.also { cache[cacheKey] = it }
    }

    suspend fun getSkipIntervals(
        imdbId: String?,
        season: Int,
        episode: Int,
        requireSkipIntroEnabled: Boolean = true,
    ): List<SkipInterval> = coroutineScope {
        if (imdbId == null) return@coroutineScope emptyList()
        val settings = providers.settings
        if (requireSkipIntroEnabled && !settings.skipIntroEnabled) return@coroutineScope emptyList()

        val cacheKey = "$imdbId:$season:$episode"
        cache[cacheKey]?.let { return@coroutineScope it }

        val introDbDeferred = async {
            if (providers.introDbConfigured) providers.episodeIntervals(imdbId, season, episode) else emptyList()
        }
        // Resolve IMDB -> season-specific MAL/AniList via Simkl full_anime_seasons
        val simklIdsDeferred = async { providers.resolveIdsForImdbEpisode(imdbId, season, episode) }
        val simklIds = simklIdsDeferred.await()
        val malId = simklIds?.mal
        val anilistId = simklIds?.anilist

        // Remap the TVDB episode number to the anime-entry-local episode number.
        val animeEpisode = if (simklIds != null) {
            val mapping = providers.getEpisodeMapping(simklIds.simklId, simklIds.type)
            mapping.firstOrNull { it.tvdbSeason == season && it.tvdbEpisode == episode }
                ?.animeEpisode
                ?: episode
        } else episode

        val aniSkipDeferred = async {
            if (malId != null) providers.aniSkipIntervals(malId, animeEpisode) else emptyList()
        }
        val animeSkipDeferred = async {
            if (anilistId != null) fetchFromAnimeSkip(anilistId, animeEpisode, season = null) else emptyList()
        }

        return@coroutineScope mergeSkipIntervalsByPriority(
            introDbDeferred.await(),
            aniSkipDeferred.await(),
            animeSkipDeferred.await(),
        ).also { cache[cacheKey] = it }
    }

    suspend fun getSkipIntervalsForMal(
        malId: String,
        episode: Int,
        requireSkipIntroEnabled: Boolean = true,
        imdbId: String? = null,
        imdbSeason: Int? = null,
        imdbEpisode: Int? = null,
    ): List<SkipInterval> = coroutineScope {
        val settings = providers.settings
        if (requireSkipIntroEnabled && !settings.skipIntroEnabled) return@coroutineScope emptyList()

        val cacheKey = "mal:$malId:$episode"
        cache[cacheKey]?.let { return@coroutineScope it }

        val aniSkipDeferred = async { providers.aniSkipIntervals(malId, episode) }

        val simklIdsDeferred = async { providers.resolveIds("mal", malId) }
        val simklIds = simklIdsDeferred.await()
        val resolvedImdbId = imdbId ?: simklIds?.imdb

        val tvdbDeferred = async {
            if (providers.introDbConfigured && resolvedImdbId != null && imdbSeason == null && simklIds != null) {
                providers.resolveEpisodeTvdb("mal", malId, episode)
            } else null
        }

        // Anime-Skip only needs the AniList id, so it must not depend on the IntroDB episode mapping.
        val anilistId = simklIds?.anilist
        val animeSkipDeferred = async {
            if (anilistId != null) fetchFromAnimeSkip(anilistId, episode, season = null) else emptyList()
        }

        var introDb = emptyList<SkipInterval>()
        if (resolvedImdbId != null && providers.introDbConfigured) {
            val tvdb = tvdbDeferred.await()
            val introDbSeason = imdbSeason ?: tvdb?.first
            if (introDbSeason != null) {
                val introDbEpisode = imdbEpisode ?: tvdb?.second ?: episode
                introDb = providers.episodeIntervals(resolvedImdbId, introDbSeason, introDbEpisode)
            }
        }

        return@coroutineScope mergeSkipIntervalsByPriority(introDb, aniSkipDeferred.await(), animeSkipDeferred.await())
            .also { cache[cacheKey] = it }
    }

    suspend fun getSkipIntervalsForKitsu(
        kitsuId: String,
        episode: Int,
        requireSkipIntroEnabled: Boolean = true,
        imdbId: String? = null,
        imdbSeason: Int? = null,
        imdbEpisode: Int? = null,
    ): List<SkipInterval> = coroutineScope {
        val settings = providers.settings
        if (requireSkipIntroEnabled && !settings.skipIntroEnabled) return@coroutineScope emptyList()

        val cacheKey = "kitsu:$kitsuId:$episode"
        cache[cacheKey]?.let { return@coroutineScope it }

        val simklIdsDeferred = async { providers.resolveIds("kitsu", kitsuId) }
        val simklIds = simklIdsDeferred.await()
        val malIdStr = simklIds?.mal
        val resolvedImdbId = imdbId ?: simklIds?.imdb

        val aniSkipDeferred = async {
            if (malIdStr != null) providers.aniSkipIntervals(malIdStr, episode) else emptyList()
        }

        val tvdbDeferred = async {
            if (providers.introDbConfigured && resolvedImdbId != null && imdbSeason == null && simklIds != null) {
                providers.resolveEpisodeTvdb("kitsu", kitsuId, episode)
            } else null
        }

        // Anime-Skip only needs the AniList id, so it must not depend on the IntroDB episode mapping.
        val anilistId = simklIds?.anilist
        val animeSkipDeferred = async {
            if (anilistId != null) fetchFromAnimeSkip(anilistId, episode, season = null) else emptyList()
        }

        var introDb = emptyList<SkipInterval>()
        if (resolvedImdbId != null && providers.introDbConfigured) {
            val tvdb = tvdbDeferred.await()
            val introDbSeason = imdbSeason ?: tvdb?.first
            if (introDbSeason != null) {
                val introDbEpisode = imdbEpisode ?: tvdb?.second ?: episode
                introDb = providers.episodeIntervals(resolvedImdbId, introDbSeason, introDbEpisode)
            }
        }

        return@coroutineScope mergeSkipIntervalsByPriority(introDb, aniSkipDeferred.await(), animeSkipDeferred.await())
            .also { cache[cacheKey] = it }
    }

    private suspend fun fetchFromAnimeSkip(anilistId: String, episode: Int, season: Int?): List<SkipInterval> {
        val settings = providers.settings
        val clientId = settings.animeSkipClientId.trim()
        if (clientId.isBlank()) return emptyList()
        if (!settings.animeSkipEnabled) return emptyList()

        return try {
            val showIds = resolveAnimeSkipShowIds(anilistId, clientId)
            if (showIds.isEmpty()) return emptyList()

            for (showId in showIds) {
                val episodes = providers.animeEpisodes(showId, clientId)
                val result = episodes
                    .filter { ep ->
                        ep.number == episode &&
                            (season == null || ep.season == season)
                    }
                    .bestAnimeSkipIntervals()
                if (result.isNotEmpty()) return result
            }
            emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun resolveAnimeSkipShowIds(anilistId: String, clientId: String): List<String> {
        animeSkipShowIdCache[anilistId]?.let { cached ->
            return if (cached == NO_ID) emptyList() else listOf(cached)
        }
        val showIds = try {
            providers.animeShows(anilistId, clientId)
        } catch (_: Exception) { emptyList() }

        if (showIds.size == 1) animeSkipShowIdCache[anilistId] = showIds[0]
        else if (showIds.isEmpty()) animeSkipShowIdCache[anilistId] = NO_ID
        return showIds
    }

    suspend fun submitIntro(
        imdbId: String,
        season: Int,
        episode: Int,
        startSec: Double,
        endSec: Double,
        segmentType: String,
    ): Boolean {
        val settings = providers.settings
        val apiKey = settings.introDbApiKey.trim()
        if (!settings.introSubmitEnabled || apiKey.isBlank()) return false

        val request = IntroSubmission(
            imdbId = imdbId,
            season = season,
            episode = episode,
            startSec = startSec,
            endSec = endSec,
            segmentType = segmentType,
        )

        return providers.submitIntro(apiKey, request)
    }

    fun clearCache() {
        cache.clear()
        animeSkipShowIdCache.clear()
        providers.clearCache()
    }
}

suspend fun resolveMovieSkipImdbId(
    contentId: String?,
    videoId: String?,
    resolveTmdb: suspend (Int) -> String?,
    resolveAnime: suspend (String, String) -> String?,
): String? {
    val ids = listOfNotNull(contentId, videoId).map(String::trim).distinct()
    val imdbPattern = Regex("tt[0-9]+")
    ids.map { it.substringBefore(':') }.firstOrNull { imdbPattern.matches(it) }?.let { return it }
    return ids.firstNotNullOfOrNull { id ->
        val parts = id.split(':')
        val value = parts.getOrNull(1)?.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
            ?: return@firstNotNullOfOrNull null
        when (parts.first().lowercase()) {
            "tmdb" -> value.toIntOrNull()?.takeIf { it > 0 }?.let { resolveTmdb(it) }
            "mal", "kitsu" -> resolveAnime(parts.first().lowercase(), value)
            else -> null
        }?.trim()?.takeIf { imdbPattern.matches(it) }
    }
}
