package com.nuvio.app.features.calendar

import com.nuvio.app.core.time.EpisodeReleaseCalendar
import com.nuvio.app.core.time.isoEpochDay

data class CalendarEntry(
    val key: String,
    val contentId: String,
    val contentType: String,
    val name: String,
    val poster: String?,
    val background: String?,
    val episode: CalendarEpisode,
    val releasedAt: Long,
)

data class CalendarDay(
    val epochDay: Long,
    val entries: List<CalendarEntry>,
)

fun buildCalendarDays(series: List<CalendarSeries>, from: Long, to: Long, calendar: EpisodeReleaseCalendar): List<CalendarDay> {
    val buckets = HashMap<Long, MutableList<CalendarEntry>>()
    val seen = HashSet<String>()
    for (show in series) {
        for (episode in show.episodes) {
            val date = calendar.localDate(episode.released) ?: continue
            val epochDay = isoEpochDay(date)
            if (epochDay < from || epochDay > to) continue
            val releasedAt = calendar.epochMs(episode.released) ?: continue
            if (!seen.add("${show.name.lowercase()}|${episode.season}|${episode.episode}|${episode.released}")) continue
            buckets.getOrPut(epochDay) { ArrayList() } += CalendarEntry(
                key = "${show.contentId}|${episode.videoId}",
                contentId = show.contentId,
                contentType = show.contentType,
                name = show.name.ifBlank { show.contentId },
                poster = show.poster,
                background = show.background,
                episode = episode,
                releasedAt = releasedAt,
            )
        }
    }
    return buckets.entries.sortedBy { it.key }.map { (epochDay, entries) ->
        CalendarDay(
            epochDay = epochDay,
            entries = entries.sortedWith(
                compareBy<CalendarEntry> { it.releasedAt }
                    .thenBy { it.name.lowercase() }
                    .thenBy { it.episode.season }
                    .thenBy { it.episode.episode },
            ),
        )
    }
}
