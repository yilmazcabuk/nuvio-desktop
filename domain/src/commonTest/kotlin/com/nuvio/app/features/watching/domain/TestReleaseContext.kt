package com.nuvio.app.features.watching.domain

import com.nuvio.app.core.time.EpisodeReleaseCalendar
import com.nuvio.app.core.time.EpisodeReleaseContext
import com.nuvio.app.core.time.isoDateFromEpochDay
import com.nuvio.app.core.time.isoEpochDay
import com.nuvio.app.core.time.parseZonedIsoDateTimeToEpochMs

private const val MillisPerDay = 86_400_000L
private val utcCalendar = EpisodeReleaseCalendar(
    localDateAtEpochMs = { isoDateFromEpochDay(it.floorDiv(MillisPerDay)) },
    localDateTimeToEpochMs = { parseZonedIsoDateTimeToEpochMs("${it}Z") },
)

internal fun testReleaseContext(
    todayIsoDate: String,
    nowEpochMs: Long = isoEpochDay(todayIsoDate) * MillisPerDay,
): EpisodeReleaseContext = EpisodeReleaseContext(todayIsoDate, nowEpochMs, utcCalendar)
