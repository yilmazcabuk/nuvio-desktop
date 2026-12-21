package com.nuvio.app.features.details

import com.nuvio.app.features.library.LibraryClock
import com.nuvio.app.features.tmdb.TmdbService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

object ImdbEpisodeRatingsRepository {
    private val ratings = LoadEpisodeRatings(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        currentTimeMs = LibraryClock::nowEpochMs,
        fetchEpisodeRatings = { toEpisodeRatings(SeriesGraphApi.getSeasonRatings(it)) },
    )

    private val loadSeriesRatings = LoadSeriesRatings(TmdbService::ensureTmdbId, ratings)

    internal suspend fun getEpisodeRatings(
        meta: MetaDetails,
        routeId: String,
        routeType: String,
    ): Map<Pair<Int, Int>, Double> = loadSeriesRatings(
        id = meta.id,
        type = meta.type,
        imdbId = meta.imdbId,
        routeId = routeId,
        routeType = routeType,
        episodes = meta.videos.map { AddonEpisodeAirDate(it.season, it.episode, it.released) },
    )

    fun clearCache() = ratings.clearCache()

    private fun toEpisodeRatings(payload: List<SeriesGraphSeasonRatingsDto>): List<ExternalEpisodeRating> =
        payload.flatMap { season ->
            season.episodes.orEmpty().mapNotNull { episode ->
                ExternalEpisodeRating(
                    season = episode.seasonNumber ?: return@mapNotNull null,
                    episode = episode.episodeNumber ?: return@mapNotNull null,
                    airDate = episode.airDate,
                    rating = episode.voteAverage?.takeIf { it > 0.0 },
                )
            }
        }
}
