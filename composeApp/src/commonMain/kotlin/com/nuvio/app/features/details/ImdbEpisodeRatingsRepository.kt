package com.nuvio.app.features.details

import com.nuvio.app.features.library.LibraryClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

object ImdbEpisodeRatingsRepository {
    private val ratings = LoadEpisodeRatings(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        currentTimeMs = LibraryClock::nowEpochMs,
        fetchEpisodeRatings = { toEpisodeRatings(SeriesGraphApi.getSeasonRatings(it)) },
    )

    internal suspend fun getEpisodeRatings(
        imdbId: String?,
        tmdbId: Int?,
        addonEpisodes: List<AddonEpisodeAirDate>,
    ): Map<Pair<Int, Int>, Double> = ratings(imdbId, tmdbId, addonEpisodes)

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
