package com.nuvio.app.features.player.skip

import com.nuvio.app.features.player.PlayerSettingsRepository
import com.nuvio.app.features.tmdb.TmdbService

object SkipIntroRepository {
    private val intervals = ResolveSkipIntervals(PlayerSkipProviders)

    suspend fun getMovieSkipIntervals(
        contentId: String?,
        videoId: String?,
        requireSkipIntroEnabled: Boolean = true,
    ) = intervals.getMovieSkipIntervals(contentId, videoId, requireSkipIntroEnabled)

    suspend fun getSkipIntervals(
        imdbId: String?,
        season: Int,
        episode: Int,
        requireSkipIntroEnabled: Boolean = true,
    ) = intervals.getSkipIntervals(imdbId, season, episode, requireSkipIntroEnabled)

    suspend fun getSkipIntervalsForMal(
        malId: String,
        episode: Int,
        requireSkipIntroEnabled: Boolean = true,
        imdbId: String? = null,
        imdbSeason: Int? = null,
        imdbEpisode: Int? = null,
    ) = intervals.getSkipIntervalsForMal(malId, episode, requireSkipIntroEnabled, imdbId, imdbSeason, imdbEpisode)

    suspend fun getSkipIntervalsForKitsu(
        kitsuId: String,
        episode: Int,
        requireSkipIntroEnabled: Boolean = true,
        imdbId: String? = null,
        imdbSeason: Int? = null,
        imdbEpisode: Int? = null,
    ) = intervals.getSkipIntervalsForKitsu(kitsuId, episode, requireSkipIntroEnabled, imdbId, imdbSeason, imdbEpisode)

    suspend fun submitIntro(
        imdbId: String,
        season: Int,
        episode: Int,
        startSec: Double,
        endSec: Double,
        segmentType: String,
    ) = intervals.submitIntro(imdbId, season, episode, startSec, endSec, segmentType)

    suspend fun verifyIntroDbApiKey(apiKey: String): Boolean = SkipIntroApi.verifyIntroDbApiKey(apiKey)
    fun clearCache() = intervals.clearCache()
}

private object PlayerSkipProviders : SkipProviders {
    override val settings: SkipSettings
        get() = PlayerSettingsRepository.uiState.value.run {
            SkipSettings(skipIntroEnabled, animeSkipEnabled, animeSkipClientId, introSubmitEnabled, introDbApiKey)
        }

    override val introDbConfigured: Boolean get() = IntroDbConfig.URL.isNotBlank()

    override suspend fun movieImdb(tmdbId: Int) = TmdbService.tmdbToImdb(tmdbId, "movie")

    private fun SimklIdResolver.ResolvedIds.toSkipIds() = SkipProviderIds(simklId, type, imdb, mal, anilist)

    override suspend fun resolveIds(source: String, id: String) = SimklIdResolver.resolveIds(source, id)?.toSkipIds()

    override suspend fun resolveIdsForImdbEpisode(imdbId: String, season: Int, episode: Int) =
        SimklIdResolver.resolveIdsForImdbEpisode(imdbId, season, episode)?.toSkipIds()

    override suspend fun getEpisodeMapping(simklId: Long, type: String) =
        SimklIdResolver.getEpisodeMapping(simklId, type).map {
            SkipEpisodeMapping(it.tvdbSeason, it.tvdbEpisode, it.animeEpisode)
        }

    override suspend fun resolveEpisodeTvdb(source: String, id: String, episode: Int) =
        SimklIdResolver.resolveEpisodeTvdb(source, id, episode)

    override suspend fun movieIntervals(imdbId: String) = SkipIntroApi.getIntroDbMovieSegments(imdbId)?.movieSkipIntervals()

    override suspend fun episodeIntervals(imdbId: String, season: Int, episode: Int): List<SkipInterval> {
        return try {
            val data = SkipIntroApi.getIntroDbSegments(imdbId, season, episode)
            if (data == null) return emptyList()
            listOfNotNull(
                data.intro.asInterval("intro"),
                data.recap.asInterval("recap"),
                data.outro.asInterval("outro"),
            )
        } catch (_: Exception) {
            emptyList()
        }
    }

    override suspend fun aniSkipIntervals(malId: String, episode: Int): List<SkipInterval> {
        return try {
            val response = SkipIntroApi.getAniSkipTimes(malId, episode)
            if (response == null) return emptyList()
            if (!response.found) return emptyList()
            response.results?.map { result ->
                SkipInterval(
                    startTime = result.interval.startTime,
                    endTime = result.interval.endTime,
                    type = result.skipType,
                    provider = "aniskip",
                )
            } ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    override suspend fun animeShows(anilistId: String, clientId: String): List<String> {
        val query = "{ findShowsByExternalId(service: ANILIST, serviceId: \"$anilistId\") { id } }"
        return SkipIntroApi.queryAnimeSkip(clientId, query)?.data?.findShowsByExternalId.orEmpty().map { it.id }
    }

    override suspend fun animeEpisodes(showId: String, clientId: String): List<AnimeEpisodeMarkers> {
        val query = "{ findEpisodesByShowId(showId: \"$showId\") { season number baseDuration timestamps { at type { name } } } }"
        return SkipIntroApi.queryAnimeSkip(clientId, query)?.data?.findEpisodesByShowId.orEmpty().map { ep ->
            AnimeEpisodeMarkers(
                number = ep.number?.toIntOrNull(),
                season = ep.season?.toIntOrNull(),
                baseDuration = ep.baseDuration,
                timestamps = ep.timestamps.orEmpty().map { AnimeMarker(it.at, it.type.name) },
            )
        }
    }

    override suspend fun submitIntro(apiKey: String, submission: IntroSubmission): Boolean = with(submission) {
        val request = SubmitIntroRequest(
            imdbId = imdbId,
            season = season,
            episode = episode,
            startSec = startSec,
            endSec = endSec,
            startMs = (startSec * 1000).toLong(),
            endMs = (endSec * 1000).toLong(),
            segmentType = segmentType,
        )

        SkipIntroApi.submitIntro(apiKey, request)
    }

    override fun clearCache() = SimklIdResolver.clearCache()
}
