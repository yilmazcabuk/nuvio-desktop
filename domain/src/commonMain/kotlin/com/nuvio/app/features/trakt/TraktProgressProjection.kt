package com.nuvio.app.features.trakt

import com.nuvio.app.features.watchprogress.WatchProgressEntry
import com.nuvio.app.features.watchprogress.WatchProgressSourceTraktHistory
import com.nuvio.app.features.watchprogress.WatchProgressSourceTraktPlayback
import com.nuvio.app.features.watchprogress.WatchProgressSourceTraktShowProgress
import com.nuvio.app.features.watchprogress.buildPlaybackVideoId

private const val TRAKT_COMPLETION_PERCENT_THRESHOLD = 90f


private data class TraktWatchedShowEpisodeSeed(
    val season: Int,
    val episode: Int,
    val watchedAt: Long,
)

class TraktProgressProjection(
    private val now: () -> Long,
    private val parseDate: (String) -> Long?,
) {
    fun mapPlaybackMovie(item: TraktPlayback, fallbackIndex: Int): WatchProgressEntry? {
        val movie = item.movie ?: return null
        val parentMetaId = normalizeTraktContentId(movie.ids, fallback = movie.title)
        if (parentMetaId.isBlank()) return null

        val progressPercent = normalizeTraktProgressPercent(item.progress) ?: return null
        if (progressPercent <= 0f) return null

        return WatchProgressEntry(
            contentType = "movie",
            parentMetaId = parentMetaId,
            parentMetaType = "movie",
            videoId = parentMetaId,
            title = movie.title ?: parentMetaId,
            lastPositionMs = 0L,
            durationMs = 0L,
            lastUpdatedEpochMs = rankedTimestamp(item.pausedAt, fallbackIndex),
            isCompleted = progressPercent >= TRAKT_COMPLETION_PERCENT_THRESHOLD,
            progressPercent = progressPercent,
            source = WatchProgressSourceTraktPlayback,
        ).normalizedCompletion()
    }

    fun mapPlaybackEpisode(item: TraktPlayback, fallbackIndex: Int): WatchProgressEntry? {
        val show = item.show ?: return null
        val episode = item.episode ?: return null
        val season = episode.season ?: return null
        val number = episode.number ?: return null

        val parentMetaId = normalizeTraktContentId(show.ids, fallback = show.title)
        if (parentMetaId.isBlank()) return null

        val progressPercent = normalizeTraktProgressPercent(item.progress) ?: return null
        if (progressPercent <= 0f) return null

        return WatchProgressEntry(
            contentType = "series",
            parentMetaId = parentMetaId,
            parentMetaType = "series",
            videoId = buildPlaybackVideoId(
                parentMetaId = parentMetaId,
                seasonNumber = season,
                episodeNumber = number,
                fallbackVideoId = episode.fallbackVideoId,
            ),
            title = show.title ?: parentMetaId,
            seasonNumber = season,
            episodeNumber = number,
            episodeTitle = episode.title,
            lastPositionMs = 0L,
            durationMs = 0L,
            lastUpdatedEpochMs = rankedTimestamp(item.pausedAt, fallbackIndex),
            isCompleted = progressPercent >= TRAKT_COMPLETION_PERCENT_THRESHOLD,
            progressPercent = progressPercent,
            source = WatchProgressSourceTraktPlayback,
        ).normalizedCompletion()
    }

    fun mapHistoryEpisode(
        show: TraktProgressMedia?,
        episode: TraktProgressEpisode?,
        watchedAt: String?,
        fallbackIndex: Int,
    ): WatchProgressEntry? {
        show ?: return null
        episode ?: return null
        val season = episode.season ?: return null
        val number = episode.number ?: return null

        val parentMetaId = normalizeTraktContentId(show.ids, fallback = show.title)
        if (parentMetaId.isBlank()) return null

        return WatchProgressEntry(
            contentType = "series",
            parentMetaId = parentMetaId,
            parentMetaType = "series",
            videoId = buildPlaybackVideoId(
                parentMetaId = parentMetaId,
                seasonNumber = season,
                episodeNumber = number,
                fallbackVideoId = episode.fallbackVideoId,
            ),
            title = show.title ?: parentMetaId,
            seasonNumber = season,
            episodeNumber = number,
            episodeTitle = episode.title,
            lastPositionMs = 1L,
            durationMs = 1L,
            lastUpdatedEpochMs = rankedTimestamp(watchedAt, fallbackIndex),
            isCompleted = true,
            progressPercent = 100f,
            source = WatchProgressSourceTraktHistory,
        )
    }

    fun mapHistoryMovie(movie: TraktProgressMedia?, watchedAt: String?, fallbackIndex: Int): WatchProgressEntry? {
        movie ?: return null
        val parentMetaId = normalizeTraktContentId(movie.ids, fallback = movie.title)
        if (parentMetaId.isBlank()) return null

        return WatchProgressEntry(
            contentType = "movie",
            parentMetaId = parentMetaId,
            parentMetaType = "movie",
            videoId = parentMetaId,
            title = movie.title ?: parentMetaId,
            lastPositionMs = 1L,
            durationMs = 1L,
            lastUpdatedEpochMs = rankedTimestamp(watchedAt, fallbackIndex),
            isCompleted = true,
            progressPercent = 100f,
            source = WatchProgressSourceTraktHistory,
        )
    }

    fun mapWatchedShowSeed(
        item: TraktWatchedShow,
        useFurthestEpisode: Boolean,
    ): WatchProgressEntry? {
        val show = item.show ?: return null
        val parentMetaId = normalizeTraktContentId(show.ids, fallback = show.title)
        if (parentMetaId.isBlank()) return null

        val completedEpisode = item.seasons
            .asSequence()
            .filter { season -> (season.number ?: 0) > 0 }
            .flatMap { season ->
                val seasonNumber = season.number ?: return@flatMap emptySequence()
                season.episodes
                    .asSequence()
                    .filter { episode -> (episode.number ?: 0) > 0 && (episode.plays ?: 1) > 0 }
                    .mapNotNull { episode ->
                        val episodeNumber = episode.number ?: return@mapNotNull null
                        TraktWatchedShowEpisodeSeed(
                            season = seasonNumber,
                            episode = episodeNumber,
                            watchedAt = rankedTimestamp(
                                isoDate = episode.lastWatchedAt ?: item.lastWatchedAt,
                                fallbackIndex = 0,
                            ),
                        )
                    }
            }
            .maxWithOrNull(
                if (useFurthestEpisode) {
                    compareBy<TraktWatchedShowEpisodeSeed>(
                        { it.season },
                        { it.episode },
                        { it.watchedAt },
                    )
                } else {
                    compareBy<TraktWatchedShowEpisodeSeed>(
                        { it.watchedAt },
                        { it.season },
                        { it.episode },
                    )
                },
            ) ?: return null

        return WatchProgressEntry(
            contentType = "series",
            parentMetaId = parentMetaId,
            parentMetaType = "series",
            videoId = buildPlaybackVideoId(
                parentMetaId = parentMetaId,
                seasonNumber = completedEpisode.season,
                episodeNumber = completedEpisode.episode,
                fallbackVideoId = null,
            ),
            title = show.title ?: parentMetaId,
            seasonNumber = completedEpisode.season,
            episodeNumber = completedEpisode.episode,
            episodeTitle = null,
            lastPositionMs = 1L,
            durationMs = 1L,
            lastUpdatedEpochMs = completedEpisode.watchedAt,
            isCompleted = true,
            progressPercent = 100f,
            source = WatchProgressSourceTraktShowProgress,
        )
    }

    fun mapShowProgressEpisode(
        contentId: String,
        season: Int,
        episode: Int,
        lastWatchedAt: String?,
    ): WatchProgressEntry {
        return WatchProgressEntry(
            contentType = "series",
            parentMetaId = contentId,
            parentMetaType = "series",
            videoId = buildPlaybackVideoId(
                parentMetaId = contentId,
                seasonNumber = season,
                episodeNumber = episode,
                fallbackVideoId = null,
            ),
            title = contentId,
            seasonNumber = season,
            episodeNumber = episode,
            episodeTitle = null,
            lastPositionMs = 1L,
            durationMs = 1L,
            lastUpdatedEpochMs = rankedTimestamp(lastWatchedAt, fallbackIndex = 0),
            isCompleted = true,
            progressPercent = 100f,
            source = WatchProgressSourceTraktShowProgress,
        )
    }

    private fun rankedTimestamp(isoDate: String?, fallbackIndex: Int): Long {
        val parsed = isoDate
            ?.takeIf { it.isNotBlank() }
            ?.let(parseDate)
        return rankedTraktTimestamp(parsed, fallbackIndex, now)
    }
}
