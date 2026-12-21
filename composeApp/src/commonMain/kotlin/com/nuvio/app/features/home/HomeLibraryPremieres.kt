package com.nuvio.app.features.home

import com.nuvio.app.core.time.parseEpisodeReleaseEpochMs
import com.nuvio.app.features.calendar.CalendarSeries
import com.nuvio.app.features.watchprogress.ContinueWatchingItem
import com.nuvio.app.features.watchprogress.buildContinueWatchingEpisodeSubtitle

internal fun libraryPremiereItems(
    series: List<CalendarSeries>,
    nowMs: Long,
    dismissedNextUpKeys: Set<String>,
    showUnairedNextUp: Boolean,
): Map<String, Pair<Long, ContinueWatchingItem>> =
    libraryPremiereItems(series, nowMs, dismissedNextUpKeys, showUnairedNextUp, ::parseEpisodeReleaseEpochMs) {
        buildContinueWatchingEpisodeSubtitle(1, 1, it)
    }

internal fun nextLibraryPremiereChangeMs(series: List<CalendarSeries>, nowMs: Long): Long? =
    nextLibraryPremiereChangeMs(series, nowMs, ::parseEpisodeReleaseEpochMs)
