package com.nuvio.app.features.calendar

import com.nuvio.app.features.details.MetaDetails
import com.nuvio.app.features.details.MetaDetailsRepository
import com.nuvio.app.features.notifications.normalizeSeriesType
import kotlinx.coroutines.CancellationException

internal suspend fun fetchEpisodeSchedule(target: CalendarTarget): EpisodeScheduleResult {
    val meta = try {
        MetaDetailsRepository.fetch(
            type = normalizeSeriesType(target.contentType),
            id = target.contentId,
            cacheResult = false,
        )
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        null
    }
    return meta?.let { EpisodeScheduleResult.Found(it.toEpisodeSchedule()) } ?: EpisodeScheduleResult.Failed
}
