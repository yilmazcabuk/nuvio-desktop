package com.nuvio.app.features.watchprogress

enum class ContinueWatchingSortMode {
    DEFAULT,
    STREAMING_STYLE,
    SPLIT_UPCOMING,
}

enum class ContinueWatchingClickAction {
    STREAM,
    DETAILS,
    DETAILS_FOR_UPCOMING,
}

data class ContinueWatchingItem(
    val parentMetaId: String,
    val parentMetaType: String,
    val videoId: String,
    val title: String,
    val subtitle: String,
    val imageUrl: String?,
    val logo: String? = null,
    val poster: String? = null,
    val background: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val episodeTitle: String? = null,
    val episodeThumbnail: String? = null,
    val pauseDescription: String? = null,
    val released: String? = null,
    val isNextUp: Boolean = false,
    val nextUpSeedSeasonNumber: Int? = null,
    val nextUpSeedEpisodeNumber: Int? = null,
    val resumePositionMs: Long,
    val resumeProgressFraction: Float? = null,
    val durationMs: Long,
    val progressFraction: Float,
    val isReleaseAlert: Boolean = false,
    val isNewSeasonRelease: Boolean = false,
    val isPremiere: Boolean = false,
    val rawPosterUrl: String? = null,
    val rawBackgroundUrl: String? = null,
    val shufflePlayback: Boolean = false,
    val isWatched: Boolean = false,
)

fun continueWatchingItemKey(item: ContinueWatchingItem): String {
    val season = item.seasonNumber ?: -1
    val episode = item.episodeNumber ?: -1
    return "${item.parentMetaId}:$season:$episode"
}

fun nextUpDismissKey(
    contentId: String,
    seasonNumber: Int?,
    episodeNumber: Int?,
): String = contentId.trim()

fun String?.isSeriesTypeForContinueWatching(): Boolean =
    equals("series", ignoreCase = true) || equals("tv", ignoreCase = true)
