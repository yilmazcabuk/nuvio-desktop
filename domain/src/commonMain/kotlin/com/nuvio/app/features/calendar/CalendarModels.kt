package com.nuvio.app.features.calendar

data class CalendarEpisode(
    val videoId: String,
    override val season: Int,
    override val episode: Int,
    val title: String? = null,
    override val released: String,
    val thumbnail: String? = null,
) : DatedEpisode

data class CalendarSeries(
    val contentId: String,
    val contentType: String,
    val name: String = "",
    val poster: String? = null,
    val background: String? = null,
    val logo: String? = null,
    val episodes: List<CalendarEpisode> = emptyList(),
    override val fetchedAt: Long,
    override val nextRefreshAt: Long,
) : CalendarTiming

data class EpisodeSchedule(
    val name: String?,
    val poster: String?,
    val background: String?,
    val logo: String?,
    val episodes: List<CalendarEpisode>,
)

sealed interface EpisodeScheduleResult {
    data class Found(val schedule: EpisodeSchedule) : EpisodeScheduleResult
    data object Failed : EpisodeScheduleResult
}

data class CalendarRemoteSeries(val series: CalendarSeries, val updatedAt: String)
