package com.nuvio.app.features.details

import com.nuvio.app.core.i18n.localizedPlayLabel
import com.nuvio.app.core.i18n.localizedResumeLabel
import com.nuvio.app.core.i18n.localizedUpNextLabel
import com.nuvio.app.core.time.episodeReleaseContext
import com.nuvio.app.features.watched.WatchedItem
import com.nuvio.app.features.watching.application.WatchingState
import com.nuvio.app.features.watching.domain.WatchingContentRef
import com.nuvio.app.features.watching.domain.WatchingSeriesActionKind
import com.nuvio.app.features.watching.domain.WatchingSeriesPrimaryAction
import com.nuvio.app.features.watching.domain.isReleasedBy
import com.nuvio.app.features.watchprogress.WatchProgressEntry

internal fun List<MetaVideo>.filterUnavailableFutureSeasons(todayIsoDate: String): List<MetaVideo> =
    filterUnavailableFutureSeasons { it.isReleasedBy(todayIsoDate) }

internal fun MetaDetails.firstReleasedPlayableEpisode(todayIsoDate: String): MetaVideo? =
    sortedPlayableEpisodes().firstOrNull { video ->
        video.isReleasedBy(todayIsoDate)
    }

internal fun MetaDetails.nextReleasedEpisodeAfter(
    completedEntry: WatchProgressEntry,
    todayIsoDate: String,
): MetaVideo? =
    nextReleasedEpisodeAfter(
        seasonNumber = completedEntry.seasonNumber,
        episodeNumber = completedEntry.episodeNumber,
        todayIsoDate = todayIsoDate,
    )

internal fun MetaDetails.nextReleasedEpisodeAfter(
    seasonNumber: Int?,
    episodeNumber: Int?,
    todayIsoDate: String,
): MetaVideo? {
    return nextReleasedEpisodeAfter(
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
        todayIsoDate = todayIsoDate,
        showUnairedNextUp = false,
    )
}

internal fun MetaDetails.nextReleasedEpisodeAfter(
    seasonNumber: Int?,
    episodeNumber: Int?,
    todayIsoDate: String,
    showUnairedNextUp: Boolean,
): MetaVideo? = nextEpisodeAfter(seasonNumber, episodeNumber, episodeReleaseContext(todayIsoDate), showUnairedNextUp)

internal data class SeriesPrimaryAction(
    val label: String,
    val videoId: String,
    val seasonNumber: Int?,
    val episodeNumber: Int?,
    val episodeTitle: String?,
    val episodeThumbnail: String?,
    val resumePositionMs: Long?,
)

internal fun MetaDetails.seriesPrimaryAction(
    entries: List<WatchProgressEntry>,
    watchedItems: List<WatchedItem>,
    todayIsoDate: String,
    preferFurthestEpisode: Boolean = true,
    showUnairedNextUp: Boolean = false,
    watchedKeys: Set<String> = emptySet(),
    allowRewatch: Boolean = false,
): SeriesPrimaryAction? = resolveSeriesAction(
    entries, watchedItems, episodeReleaseContext(todayIsoDate), preferFurthestEpisode, showUnairedNextUp,
    watchedKeys, WatchingState::isEpisodeWatched, allowRewatch,
)?.toLegacySeriesPrimaryAction()

internal fun MetaDetails.seriesPrimaryAction(
    content: WatchingContentRef,
    entries: List<WatchProgressEntry>,
    watchedItems: List<WatchedItem>,
    todayIsoDate: String,
    preferFurthestEpisode: Boolean = true,
    showUnairedNextUp: Boolean = false,
    allowRewatch: Boolean = false,
): SeriesPrimaryAction? = resolveSeriesAction(
    content, entries, watchedItems, episodeReleaseContext(todayIsoDate), preferFurthestEpisode, showUnairedNextUp, allowRewatch,
)?.toLegacySeriesPrimaryAction()

internal fun MetaVideo.playLabel(): String =
    localizedPlayLabel(seasonNumber = season, episodeNumber = episode)

internal fun MetaVideo.upNextLabel(): String =
    localizedUpNextLabel(seasonNumber = season, episodeNumber = episode)

internal fun WatchProgressEntry.resumeLabel(): String =
    localizedResumeLabel(seasonNumber = seasonNumber, episodeNumber = episodeNumber)

internal fun MetaVideo.isReleasedBy(todayIsoDate: String): Boolean =
    isReleasedBy(
        releaseContext = episodeReleaseContext(todayIsoDate),
        releasedDate = released,
        available = available,
    )

private fun WatchingSeriesPrimaryAction.toLegacySeriesPrimaryAction(): SeriesPrimaryAction =
    SeriesPrimaryAction(
        label = when (kind) {
            WatchingSeriesActionKind.Play -> localizedPlayLabel(seasonNumber, episodeNumber)
            WatchingSeriesActionKind.UpNext -> localizedUpNextLabel(seasonNumber, episodeNumber)
            WatchingSeriesActionKind.Resume -> localizedResumeLabel(seasonNumber, episodeNumber)
        },
        videoId = videoId,
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
        episodeTitle = episodeTitle,
        episodeThumbnail = episodeThumbnail,
        resumePositionMs = resumePositionMs,
    )
