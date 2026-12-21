package com.nuvio.app.features.calendar

import com.nuvio.app.features.details.MetaDetails
import com.nuvio.app.features.details.MetaVideo

fun MetaDetails.toEpisodeSchedule(): EpisodeSchedule = EpisodeSchedule(
    name = name.cleaned(),
    poster = poster.cleaned(),
    background = background.cleaned(),
    logo = logo.cleaned(),
    episodes = videos.mapNotNull { it.toCalendarEpisode() },
)

private fun MetaVideo.toCalendarEpisode(): CalendarEpisode? {
    val videoId = id.cleaned() ?: return null
    val seasonNumber = season?.takeIf { it > 0 } ?: return null
    val episodeNumber = episode?.takeIf { it > 0 } ?: return null
    val releasedValue = released.cleaned() ?: return null
    return CalendarEpisode(
        videoId = videoId,
        season = seasonNumber,
        episode = episodeNumber,
        title = title.cleaned(),
        released = releasedValue,
        thumbnail = thumbnail.cleaned(),
    )
}

private fun String?.cleaned(): String? = this?.trim()?.takeIf { it.isNotEmpty() }
