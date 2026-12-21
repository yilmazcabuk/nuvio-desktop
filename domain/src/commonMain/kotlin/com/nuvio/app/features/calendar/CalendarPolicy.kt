package com.nuvio.app.features.calendar

import com.nuvio.app.core.time.isoDateFromEpochDay

private const val HOUR_MS = 3_600_000L
const val CALENDAR_DAY_MS = 24 * HOUR_MS

const val CALENDAR_MAX_EPISODES = 60
const val CALENDAR_PAST_WINDOW_MS = 62 * CALENDAR_DAY_MS
const val CALENDAR_STALE_MS = 60 * CALENDAR_DAY_MS
const val CALENDAR_AFTER_AIR_MS = 3 * HOUR_MS
const val CALENDAR_MAX_WAIT_MS = 7 * CALENDAR_DAY_MS
const val CALENDAR_AIRING_RECHECK_MS = 2 * CALENDAR_DAY_MS
const val CALENDAR_RECENT_AIR_MS = 14 * CALENDAR_DAY_MS
const val CALENDAR_IDLE_RECHECK_MS = 14 * CALENDAR_DAY_MS
const val CALENDAR_ENDED_RECHECK_MS = 30 * CALENDAR_DAY_MS
private const val FIRST_RETRY_MS = 30 * 60_000L
private const val MAX_RETRY_MS = CALENDAR_DAY_MS

data class CalendarTarget(
    val contentId: String,
    val contentType: String,
    val name: String,
    val poster: String?,
    val background: String?,
    val logo: String?,
)

interface DatedEpisode {
    val season: Int
    val episode: Int
    val released: String
}

interface CalendarTiming {
    val fetchedAt: Long
    val nextRefreshAt: Long
}

class CalendarPolicy(private val parseEpisodeReleaseEpochMs: (String) -> Long?) {
    fun <T : DatedEpisode> trimCalendarEpisodes(episodes: List<T>, nowMs: Long): List<T> {
        val cutoff = nowMs - CALENDAR_PAST_WINDOW_MS
        val skipBefore = isoDateFromEpochDay((cutoff - CALENDAR_DAY_MS).floorDiv(CALENDAR_DAY_MS))
        val seen = HashSet<Long>()
        val dated = episodes.asSequence()
            .filterNot { it.released.isIsoDayBefore(skipBefore) }
            .mapNotNull { episode ->
                val releasedAt = parseEpisodeReleaseEpochMs(episode.released) ?: return@mapNotNull null
                if (releasedAt < cutoff) null else releasedAt to episode
            }
            .sortedBy { it.first }
            .filter { (_, episode) -> seen.add(episode.season.toLong() shl 32 or episode.episode.toLong()) }
            .toList()
        val split = dated.indexOfFirst { it.first > nowMs }.let { if (it < 0) dated.size else it }
        val upcoming = minOf(dated.size - split, maxOf(CALENDAR_MAX_EPISODES / 2, CALENDAR_MAX_EPISODES - split))
        val aired = minOf(split, CALENDAR_MAX_EPISODES - upcoming)
        return dated.subList(split - aired, split + upcoming).map { it.second }
    }

    private fun String.isIsoDayBefore(day: String): Boolean =
        length >= day.length && this[4] == '-' && this[7] == '-' && compareTo(day) < 0

    fun nextCalendarRefreshAt(
        episodes: List<DatedEpisode>,
        nowMs: Long,
        hasOlderEpisodes: Boolean = false,
    ): Long {
        var upcoming = Long.MAX_VALUE
        var latestAired = Long.MIN_VALUE
        for (episode in episodes) {
            val releasedAt = parseEpisodeReleaseEpochMs(episode.released) ?: continue
            if (releasedAt > nowMs) {
                if (releasedAt < upcoming) upcoming = releasedAt
            } else if (releasedAt > latestAired) {
                latestAired = releasedAt
            }
        }
        return when {
            upcoming != Long.MAX_VALUE -> minOf(upcoming + CALENDAR_AFTER_AIR_MS, nowMs + CALENDAR_MAX_WAIT_MS)
            latestAired >= nowMs - CALENDAR_RECENT_AIR_MS -> nowMs + CALENDAR_AIRING_RECHECK_MS
            latestAired != Long.MIN_VALUE -> nowMs + CALENDAR_MAX_WAIT_MS
            hasOlderEpisodes -> nowMs + CALENDAR_ENDED_RECHECK_MS
            else -> nowMs + CALENDAR_IDLE_RECHECK_MS
        }
    }
}

fun calendarRetryAt(failures: Int, nowMs: Long): Long {
    val shift = (failures - 1).coerceIn(0, 6)
    return nowMs + (FIRST_RETRY_MS shl shift).coerceAtMost(MAX_RETRY_MS)
}

fun isCalendarDue(series: CalendarTiming?, retryAt: Long?, nowMs: Long): Boolean {
    if (retryAt != null && retryAt > nowMs) return false
    return series == null || series.nextRefreshAt <= nowMs
}

fun isCalendarStale(series: CalendarTiming, nowMs: Long): Boolean =
    series.fetchedAt < nowMs - CALENDAR_STALE_MS
