package com.nuvio.app.features.notifications

import com.nuvio.app.features.calendar.CalendarSeries

fun planReleaseNotifications(
    series: List<CalendarSeries>,
    profileId: Int,
    today: String,
    localDate: (String?) -> String?,
): List<EpisodeAlert> {
    val episodes = series.asSequence().flatMap { show ->
        show.episodes.asSequence().mapNotNull { episode ->
            val date = localDate(episode.released) ?: return@mapNotNull null
            ReleaseEpisode(
                contentType = show.contentType,
                contentId = show.contentId,
                showName = show.name.ifBlank { show.contentId },
                episodeId = episode.videoId,
                season = episode.season,
                episode = episode.episode,
                title = episode.title,
                releaseDateIso = date,
                backdrop = show.background ?: episode.thumbnail ?: show.poster,
            )
        }
    }
    return upcomingEpisodeAlerts(profileId, today, episodes)
}
