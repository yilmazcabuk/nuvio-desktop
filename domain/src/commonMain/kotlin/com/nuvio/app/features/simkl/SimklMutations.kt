package com.nuvio.app.features.simkl

import com.nuvio.app.features.tracking.TrackingHistoryItem
import com.nuvio.app.features.tracking.TrackingMediaKind
import com.nuvio.app.features.tracking.TrackingMediaReference
import com.nuvio.app.features.tracking.TrackingMutationResult

data class SimklMutationReceipt(
    val result: TrackingMutationResult,
    val mutation: SimklCommittedMutation,
    val requiresReconciliation: Boolean = false,
)

sealed interface SimklCommittedMutation {
    data class MoveToList(
        val items: List<SimklResolvedListMutation>,
    ) : SimklCommittedMutation

    data class AddToHistory(
        val items: List<SimklResolvedHistoryMutation>,
    ) : SimklCommittedMutation

    data class RemoveFromHistory(
        val items: List<TrackingMediaReference>,
        val deleted: SimklDeletedCounts,
    ) : SimklCommittedMutation
}

data class SimklResolvedListMutation(
    val request: TrackingMediaReference,
    val status: SimklListStatus,
    val responseMedia: SimklMedia,
    val resolvedMediaType: SimklMediaType? = null,
    val animeType: String? = null,
)

data class SimklResolvedHistoryMutation(
    val request: TrackingHistoryItem,
    val status: SimklListStatus?,
    val mediaType: SimklMediaType?,
    val animeType: String?,
)

data class SimklDeletedCounts(
    val movies: Int = 0,
    val shows: Int = 0,
    val episodes: Int = 0,
)

enum class SimklScrobbleOutcome {
    START,
    PAUSE,
    SCROBBLE,
}

data class SimklScrobbleResult(
    val outcome: SimklScrobbleOutcome,
    val playbackId: Long?,
    val progress: Double,
    val mediaType: SimklMediaType,
    val media: SimklMedia,
    val episode: SimklPlaybackEpisode?,
    val watchedAt: String? = null,
)

fun SimklMedia.mergeMissing(fallback: SimklMedia?): SimklMedia {
    if (fallback == null) return this
    return copy(
        title = title?.takeIf(String::isNotBlank) ?: fallback.title,
        poster = poster?.takeIf(String::isNotBlank) ?: fallback.poster,
        year = year ?: fallback.year,
        runtime = runtime ?: fallback.runtime,
        ids = fallback.ids + ids,
    )
}

fun TrackingMediaReference.toSimklMedia(): SimklMedia = SimklMedia(
    title = title?.takeIf(String::isNotBlank),
    year = year,
    ids = buildMap {
        ids.simkl?.let { put("simkl", SimklId(it.toString(), isText = false)) }
        ids.imdb?.trim()?.takeIf(String::isNotEmpty)?.let { put("imdb", SimklId(it)) }
        ids.tmdb?.let { put("tmdb", SimklId(it.toString(), isText = false)) }
        ids.tvdb?.trim()?.takeIf(String::isNotEmpty)?.let {
            val number = it.toLongOrNull()
            put("tvdb", SimklId(number?.toString() ?: it, isText = number == null))
        }
        ids.mal?.let { put("mal", SimklId(it.toString(), isText = false)) }
        ids.anidb?.let { put("anidb", SimklId(it.toString(), isText = false)) }
        ids.anilist?.let { put("anilist", SimklId(it.toString(), isText = false)) }
        ids.kitsu?.let { put("kitsu", SimklId(it.toString(), isText = false)) }
    },
)

fun TrackingMediaKind.toSimklMediaType(): SimklMediaType = when (this) {
    TrackingMediaKind.MOVIE -> SimklMediaType.MOVIES
    TrackingMediaKind.SHOW -> SimklMediaType.SHOWS
    TrackingMediaKind.ANIME -> SimklMediaType.ANIME
}
