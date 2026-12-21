package com.nuvio.app.features.watching.domain

import com.nuvio.app.core.media.isEpisodicType
import com.nuvio.app.core.time.EpisodeReleaseContext

const val DefaultContinueWatchingLimit = 20

private val watchingProgressRecencyComparator =
    compareBy<WatchingProgressRecord> { record -> record.lastUpdatedEpochMs }
        .thenBy { record -> record.seasonNumber ?: 0 }
        .thenBy { record -> record.episodeNumber ?: 0 }
        .thenBy(WatchingProgressRecord::lastPositionMs)
        .thenBy(WatchingProgressRecord::isCompleted)
        .thenBy(WatchingProgressRecord::identityKey)
        .thenBy(WatchingProgressRecord::videoId)

fun String?.isSeriesLikeWatchingContentType(includeAnime: Boolean = false): Boolean =
    isEpisodicType(includeAnime)

fun isMalformedNextUpSeedContentId(contentId: String?): Boolean {
    val trimmed = contentId?.trim().orEmpty()
    if (trimmed.isEmpty()) return true
    return when (trimmed.lowercase()) {
        "tmdb", "imdb", "trakt", "tmdb:", "imdb:", "trakt:" -> true
        else -> false
    }
}

private fun WatchingContentRef.matchesWatchingContent(content: WatchingContentRef): Boolean {
    val bothSeriesLike = type.isSeriesLikeWatchingContentType() &&
        content.type.isSeriesLikeWatchingContentType()
    return if (bothSeriesLike) {
        id.trim() == content.id.trim()
    } else {
        this == content
    }
}

fun resumeProgressForSeries(
    content: WatchingContentRef,
    progressRecords: List<WatchingProgressRecord>,
): WatchingProgressRecord? = progressRecords
    .filter { record -> record.content.matchesWatchingContent(content) }
    .maxWithOrNull(watchingProgressRecencyComparator)
    ?.takeUnless { record -> record.isCompleted }

fun continueWatchingProgressEntries(
    progressRecords: List<WatchingProgressRecord>,
    limit: Int = DefaultContinueWatchingLimit,
): List<WatchingProgressRecord> {
    val (seriesEntries, nonSeriesEntries) = progressRecords.partition { record ->
        record.content.type.isSeriesLikeWatchingContentType() ||
            (record.seasonNumber != null && record.episodeNumber != null)
    }
    val latestPerSeries = seriesEntries
        .groupBy { record -> record.content.id.trim() }
        .values
        .mapNotNull { entries -> entries.maxWithOrNull(watchingProgressRecencyComparator) }

    return (nonSeriesEntries + latestPerSeries)
        .filterNot { record -> record.isCompleted }
        .sortedByDescending { record -> record.lastUpdatedEpochMs }
        .take(limit)
}

fun shouldPreferResume(
    resumeRecord: WatchingProgressRecord?,
    latestCompletedEpisode: WatchingCompletedEpisode?,
): Boolean = resumeRecord != null &&
    (latestCompletedEpisode == null || resumeRecord.lastUpdatedEpochMs > latestCompletedEpisode.markedAtEpochMs)

fun nextReleasedEpisodeAfter(
    content: WatchingContentRef,
    episodes: List<WatchingReleasedEpisode>,
    seasonNumber: Int?,
    episodeNumber: Int?,
    releaseContext: EpisodeReleaseContext,
    showUnairedNextUp: Boolean = false,
): WatchingReleasedEpisode? {
    val sortedEpisodes = episodes.sortedWith(
        compareBy<WatchingReleasedEpisode>({ normalizeSeasonNumber(it.seasonNumber) }, { it.episodeNumber ?: 0 }),
    )
    val index = nextEpisodeIndexInViewingOrder(
        content = content,
        sortedEpisodes = sortedEpisodes,
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
        releaseContext = releaseContext,
        showUnairedNextUp = showUnairedNextUp,
    ) ?: return null
    return sortedEpisodes[index]
}

/** Preserves the caller's episode order and lets metadata adapters retain the original video. */
fun nextEpisodeIndexInViewingOrder(
    content: WatchingContentRef,
    sortedEpisodes: List<WatchingReleasedEpisode>,
    seasonNumber: Int?,
    episodeNumber: Int?,
    releaseContext: EpisodeReleaseContext,
    showUnairedNextUp: Boolean,
): Int? {
    val watchedVideoId = buildPlaybackVideoId(content, seasonNumber, episodeNumber)
    var watchedIndex = sortedEpisodes.indexOfFirst { episode ->
        buildPlaybackVideoId(content, episode.seasonNumber, episode.episodeNumber, episode.videoId) == watchedVideoId
    }

    // Fallback: if the seed wasn't found by season+episode (anime with absolute
    // numbering on Trakt vs multi-season on addon), try global index matching.
    if (watchedIndex < 0 && seasonNumber != null && episodeNumber != null) {
        val mainEpisodes = sortedEpisodes.filter { episode -> normalizeSeasonNumber(episode.seasonNumber) > 0 }
        val addonSeasons = mainEpisodes.mapTo(mutableSetOf()) { episode ->
            normalizeSeasonNumber(episode.seasonNumber)
        }
        if (seasonNumber == 1 && addonSeasons.size > 1 && episodeNumber > 0) {
            val globalIndex = episodeNumber - 1
            if (globalIndex in mainEpisodes.indices) {
                watchedIndex = sortedEpisodes.indexOf(mainEpisodes[globalIndex])
            }
        }
    }

    if (watchedIndex < 0) return null

    val watchedEpisodeSeason = sortedEpisodes[watchedIndex].seasonNumber
    return (watchedIndex + 1 until sortedEpisodes.size).firstOrNull { index ->
        val episode = sortedEpisodes[index]
        normalizeSeasonNumber(episode.seasonNumber) > 0 && shouldSurfaceNextEpisode(
            watchedSeasonNumber = watchedEpisodeSeason,
            candidateSeasonNumber = episode.seasonNumber,
            releaseContext = releaseContext,
            releasedDate = episode.releasedDate,
            showUnairedNextUp = showUnairedNextUp,
            available = episode.available,
        )
    }
}

fun decideSeriesPrimaryAction(
    content: WatchingContentRef,
    episodes: List<WatchingReleasedEpisode>,
    progressRecords: List<WatchingProgressRecord>,
    watchedRecords: List<WatchingWatchedRecord>,
    releaseContext: EpisodeReleaseContext,
    preferFurthestEpisode: Boolean = true,
    showUnairedNextUp: Boolean = false,
    defaultVideoId: String? = null,
    allowRewatch: Boolean = false,
): WatchingSeriesPrimaryAction? {
    val resumeRecord = resumeProgressForSeries(
        content = content,
        progressRecords = progressRecords,
    )
    val latestCompletedEpisode = latestCompletedSeriesEpisode(
        content = content,
        progressRecords = progressRecords,
        watchedRecords = watchedRecords,
        preferFurthestEpisode = preferFurthestEpisode,
    )

    if (shouldPreferResume(resumeRecord = resumeRecord, latestCompletedEpisode = latestCompletedEpisode)) {
        return resumeRecord?.toResumeAction()
    }

    val nextEpisode = if (latestCompletedEpisode != null) {
        nextReleasedEpisodeAfter(
            content = content,
            episodes = episodes,
            seasonNumber = latestCompletedEpisode.seasonNumber,
            episodeNumber = latestCompletedEpisode.episodeNumber,
            releaseContext = releaseContext,
            showUnairedNextUp = showUnairedNextUp,
        )
    } else {
        null
    }

    if (latestCompletedEpisode != null && nextEpisode == null && !allowRewatch) return null

    val playbackEpisode = nextEpisode ?: run {
        val sorted = episodes
            .sortedWith(compareBy<WatchingReleasedEpisode>({ normalizeSeasonNumber(it.seasonNumber) }, { it.episodeNumber ?: 0 }))
        val released = sorted.filter { episode ->
            isReleasedBy(
                releaseContext = releaseContext,
                releasedDate = episode.releasedDate,
                available = episode.available,
            )
        }
        defaultVideoId?.takeIf { latestCompletedEpisode == null }
            ?.let { videoId -> released.firstOrNull { it.videoId == videoId } }
            ?: released.firstOrNull { normalizeSeasonNumber(it.seasonNumber) > 0 }
            ?: released.firstOrNull()
    }

    return playbackEpisode?.let { episode ->
        WatchingSeriesPrimaryAction(
            kind = if (nextEpisode != null) WatchingSeriesActionKind.UpNext else WatchingSeriesActionKind.Play,
            videoId = buildPlaybackVideoId(
                content = content,
                seasonNumber = episode.seasonNumber,
                episodeNumber = episode.episodeNumber,
                fallbackVideoId = episode.videoId,
            ),
            seasonNumber = episode.seasonNumber,
            episodeNumber = episode.episodeNumber,
            episodeTitle = episode.title,
            episodeThumbnail = episode.thumbnail,
            resumePositionMs = null,
        )
    }
}

fun buildPlaybackVideoId(
    content: WatchingContentRef,
    seasonNumber: Int?,
    episodeNumber: Int?,
    fallbackVideoId: String? = null,
): String =
    if (seasonNumber != null && episodeNumber != null) {
        "${content.id}:$seasonNumber:$episodeNumber"
    } else {
        fallbackVideoId?.takeIf { it.isNotBlank() } ?: content.id
    }

private fun WatchingProgressRecord.toResumeAction(): WatchingSeriesPrimaryAction =
    WatchingSeriesPrimaryAction(
        kind = WatchingSeriesActionKind.Resume,
        videoId = videoId,
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
        episodeTitle = episodeTitle,
        episodeThumbnail = episodeThumbnail,
        resumePositionMs = lastPositionMs,
    )
