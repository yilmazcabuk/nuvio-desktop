package com.nuvio.app.features.calendar

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class StoredCalendarEpisode(
    @SerialName("video_id") val videoId: String,
    val season: Int,
    val episode: Int,
    val title: String? = null,
    val released: String,
    val thumbnail: String? = null,
) {
    fun episode() = CalendarEpisode(videoId, season, episode, title, released, thumbnail)
}

private fun CalendarEpisode.stored() = StoredCalendarEpisode(videoId, season, episode, title, released, thumbnail)

@Serializable
internal data class StoredCalendarSeries(
    @SerialName("content_id") val contentId: String,
    @SerialName("content_type") val contentType: String,
    val name: String = "",
    val poster: String? = null,
    val background: String? = null,
    val logo: String? = null,
    val episodes: List<StoredCalendarEpisode> = emptyList(),
    @SerialName("fetched_at") val fetchedAt: Long,
    @SerialName("next_refresh_at") val nextRefreshAt: Long,
) {
    fun series() = CalendarSeries(
        contentId, contentType, name, poster, background, logo, episodes.map { it.episode() }, fetchedAt, nextRefreshAt,
    )
}

internal fun CalendarSeries.stored() = StoredCalendarSeries(
    contentId, contentType, name, poster, background, logo, episodes.map { it.stored() }, fetchedAt, nextRefreshAt,
)

@Serializable
internal data class StoredCalendarRetry(
    val failures: Int,
    @SerialName("retry_at") val retryAt: Long,
)

@Serializable
internal data class StoredCalendarSnapshot(
    val series: List<StoredCalendarSeries> = emptyList(),
    val cursor: Long? = null,
    val pending: Set<String> = emptySet(),
    val retries: Map<String, StoredCalendarRetry> = emptyMap(),
) {
    fun snapshot() = CalendarSnapshot(
        series.map { it.series() }, cursor, pending, retries.mapValues { (_, retry) -> CalendarRetry(retry.failures, retry.retryAt) },
    )
}

internal fun CalendarSnapshot.stored() = StoredCalendarSnapshot(
    series.map { it.stored() }, cursor, pending, retries.mapValues { (_, retry) -> StoredCalendarRetry(retry.failures, retry.retryAt) },
)
