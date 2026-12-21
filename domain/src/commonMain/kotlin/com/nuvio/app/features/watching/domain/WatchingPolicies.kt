package com.nuvio.app.features.watching.domain

import com.nuvio.app.core.time.EpisodeReleaseContext

private const val CompletionThresholdFraction = 0.90
private const val ProgressStoreThresholdMs = 1_000L
private const val UpcomingNextSeasonWindowDays = 7

/**
 * Streams shorter than this are treated as error/placeholder clips (e.g. debrid
 * cache-sync placeholders, "service unavailable" error videos, RAR-only torrents),
 * not real episodes. Mirrors the internal-player guard in NuvioTV.
 */
private const val MinRealContentDurationMs = 121_000L

fun watchedKey(
    content: WatchingContentRef,
    seasonNumber: Int? = null,
    episodeNumber: Int? = null,
): String = "${content.type.trim()}:${content.id.trim()}:${seasonNumber ?: -1}:${episodeNumber ?: -1}"

fun shouldStoreProgress(
    positionMs: Long,
    durationMs: Long,
): Boolean = !isShortPlaceholderDuration(durationMs) && positionMs >= ProgressStoreThresholdMs

fun isProgressComplete(
    positionMs: Long,
    durationMs: Long,
    isEnded: Boolean,
): Boolean {
    if (isShortPlaceholderDuration(durationMs)) return false
    if (isEnded) return true
    if (durationMs <= 0L) return false

    val watchedFraction = positionMs.toDouble() / durationMs.toDouble()
    return watchedFraction >= CompletionThresholdFraction
}

/**
 * Returns `true` when the duration looks like an error clip or debrid cache-sync
 * placeholder rather than real content. A zero/negative duration is left to the
 * normal path so that players which only report "ended" still work.
 */
fun isShortPlaceholderDuration(durationMs: Long): Boolean =
    durationMs in 1 until MinRealContentDurationMs

fun isReleasedBy(
    releaseContext: EpisodeReleaseContext,
    releasedDate: String?,
    available: Boolean = true,
): Boolean = available && releaseContext.hasAired(releasedDate) != false

fun canMarkContinueWatching(
    isCloudFile: Boolean,
    isNextUp: Boolean,
    releasedDate: String?,
    releaseContext: EpisodeReleaseContext,
): Boolean = !isCloudFile && (!isNextUp || isReleasedBy(releaseContext, releasedDate))

internal fun shouldSurfaceNextEpisode(
    watchedSeasonNumber: Int?,
    candidateSeasonNumber: Int?,
    releaseContext: EpisodeReleaseContext,
    releasedDate: String?,
    showUnairedNextUp: Boolean,
    available: Boolean = true,
): Boolean {
    val isSeasonRollover = normalizeSeasonNumber(candidateSeasonNumber) != normalizeSeasonNumber(watchedSeasonNumber)
    if (!available) {
        val daysUntilRelease = releaseContext.daysUntil(releasedDate) ?: return false
        if (daysUntilRelease <= 0) return true
        if (!showUnairedNextUp) return false
        return !isSeasonRollover || daysUntilRelease <= UpcomingNextSeasonWindowDays
    }
    if (!isSeasonRollover) {
        return showUnairedNextUp || isReleasedBy(releaseContext, releasedDate)
    }

    if (releaseContext.hasAired(releasedDate) == true) return true
    if (!showUnairedNextUp) return false

    val daysUntilRelease = releaseContext.daysUntil(releasedDate) ?: return false
    return daysUntilRelease in 0..UpcomingNextSeasonWindowDays
}

fun releasedEpisodes(
    episodes: List<WatchingReleasedEpisode>,
    releaseContext: EpisodeReleaseContext,
): List<WatchingReleasedEpisode> = episodes.filter { episode ->
    isReleasedBy(
        releaseContext = releaseContext,
        releasedDate = episode.releasedDate,
        available = episode.available,
    )
}

fun releasedMainSeasonEpisodes(
    episodes: List<WatchingReleasedEpisode>,
    releaseContext: EpisodeReleaseContext,
): List<WatchingReleasedEpisode> = releasedEpisodes(
    episodes = episodes,
    releaseContext = releaseContext,
).filter { episode ->
    normalizeSeasonNumber(episode.seasonNumber) > 0
}

fun hasWatchedAllMainSeasonEpisodes(
    episodes: List<WatchingReleasedEpisode>,
    releaseContext: EpisodeReleaseContext,
    isEpisodeWatched: (WatchingReleasedEpisode) -> Boolean,
): Boolean {
    val mainSeasonEpisodes = releasedMainSeasonEpisodes(
        episodes = episodes,
        releaseContext = releaseContext,
    )
    return mainSeasonEpisodes.isNotEmpty() && mainSeasonEpisodes.all(isEpisodeWatched)
}

fun latestCompletedSeriesEpisode(
    content: WatchingContentRef,
    progressRecords: List<WatchingProgressRecord>,
    watchedRecords: List<WatchingWatchedRecord>,
    preferFurthestEpisode: Boolean = true,
): WatchingCompletedEpisode? {
    val ordering = if (preferFurthestEpisode) {
        compareBy<WatchingCompletedEpisode>(
            { normalizeSeasonNumber(it.seasonNumber) },
            { it.episodeNumber },
            { it.markedAtEpochMs },
        )
    } else {
        compareBy<WatchingCompletedEpisode>(
            { it.markedAtEpochMs },
            { normalizeSeasonNumber(it.seasonNumber) },
            { it.episodeNumber },
        )
    }
    val allMarkers = buildList {
        progressRecords
            .asSequence()
            .filter { record ->
                record.content == content &&
                    record.isCompleted &&
                    record.seasonNumber != null &&
                    record.episodeNumber != null
            }
            .mapNotNullTo(this) { record ->
                val seasonNumber = record.seasonNumber ?: return@mapNotNullTo null
                val episodeNumber = record.episodeNumber ?: return@mapNotNullTo null
                WatchingCompletedEpisode(
                    seasonNumber = seasonNumber,
                    episodeNumber = episodeNumber,
                    markedAtEpochMs = record.lastUpdatedEpochMs,
                )
            }
        watchedRecords
            .asSequence()
            .filter { record ->
                record.content == content &&
                    record.seasonNumber != null &&
                    record.episodeNumber != null
            }
            .mapNotNullTo(this) { record ->
                val seasonNumber = record.seasonNumber ?: return@mapNotNullTo null
                val episodeNumber = record.episodeNumber ?: return@mapNotNullTo null
                WatchingCompletedEpisode(
                    seasonNumber = seasonNumber,
                    episodeNumber = episodeNumber,
                    markedAtEpochMs = record.markedAtEpochMs,
                )
            }
    }
    return allMarkers.maxWithOrNull(ordering)
}

fun normalizeSeasonNumber(seasonNumber: Int?): Int = seasonNumber?.coerceAtLeast(0) ?: 0
