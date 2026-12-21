package com.nuvio.app.features.notifications

import kotlin.math.abs

const val EpisodeReleaseNotificationHour = 9
const val EpisodeReleaseNotificationMinute = 0

fun buildTrackedShowKey(
    type: String,
    id: String,
): String = "${normalizeSeriesType(type)}:${id.trim()}"

fun normalizeSeriesType(type: String): String = when (type.trim().lowercase()) {
    "tv", "show", "series", "tvshow" -> "series"
    else -> type.trim().lowercase()
}

fun isSeriesLibraryType(type: String): Boolean = normalizeSeriesType(type) == "series"

fun buildEpisodeReleaseNotificationId(
    profileId: Int,
    contentType: String,
    contentId: String,
    episodeId: String,
    releaseDateIso: String,
): String {
    val contentHash = abs(buildTrackedShowKey(contentType, contentId).hashCode())
    val episodeHash = abs(episodeId.trim().ifBlank { releaseDateIso }.hashCode())
    return "episode-release-$profileId-$contentHash-$episodeHash-$releaseDateIso"
}

data class ReleaseEpisode(
    val contentType: String,
    val contentId: String,
    val showName: String,
    val episodeId: String,
    val season: Int,
    val episode: Int,
    val title: String?,
    val releaseDateIso: String,
    val backdrop: String?,
)

data class EpisodeAlert(val id: String, val episode: ReleaseEpisode)

fun upcomingEpisodeAlerts(
    profileId: Int,
    todayIsoDate: String,
    episodes: Sequence<ReleaseEpisode>,
): List<EpisodeAlert> = episodes
    .filter { it.releaseDateIso >= todayIsoDate }
    .sortedBy { it.releaseDateIso }
    .map { episode ->
        val id = buildEpisodeReleaseNotificationId(
            profileId, episode.contentType, episode.contentId, episode.episodeId, episode.releaseDateIso,
        )
        EpisodeAlert(id, episode)
    }
    .toList()
