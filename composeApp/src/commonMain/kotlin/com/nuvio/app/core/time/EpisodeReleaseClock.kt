package com.nuvio.app.core.time

internal val viewerCalendar = EpisodeReleaseCalendar(
    localDateAtEpochMs = EpisodeReleaseDatePlatform::localIsoDateAtEpochMs,
    localDateTimeToEpochMs = EpisodeReleaseDatePlatform::localDateTimeToEpochMs,
)

internal fun episodeReleaseContext(todayIsoDate: String): EpisodeReleaseContext =
    EpisodeReleaseContext(todayIsoDate, EpisodeReleaseDatePlatform.nowEpochMs(), viewerCalendar)

internal fun parseEpisodeReleaseLocalDate(raw: String?): String? = viewerCalendar.localDate(raw)

internal fun parseEpisodeReleaseEpochMs(raw: String?): Long? = viewerCalendar.epochMs(raw)

internal fun isEpisodeReleaseAired(
    raw: String?,
    nowEpochMs: Long = EpisodeReleaseDatePlatform.nowEpochMs(),
): Boolean? = viewerCalendar.hasAired(raw, nowEpochMs)

internal fun daysUntilEpisodeRelease(
    todayIsoDate: String,
    releasedDate: String?,
): Int? = viewerCalendar.daysUntil(todayIsoDate, releasedDate)
