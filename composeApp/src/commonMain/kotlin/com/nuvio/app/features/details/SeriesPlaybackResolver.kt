package com.nuvio.app.features.details

import com.nuvio.app.core.i18n.localizedPlayLabel
import com.nuvio.app.core.i18n.localizedResumeLabel
import com.nuvio.app.core.i18n.localizedUpNextLabel
import com.nuvio.app.core.time.episodeReleaseContext
import com.nuvio.app.features.watched.WatchedItem
import com.nuvio.app.features.watched.watchedItemKey
import com.nuvio.app.features.watching.adapters.toDomainProgressRecord
import com.nuvio.app.features.watching.adapters.toDomainReleasedEpisode
import com.nuvio.app.features.watching.adapters.toDomainWatchedRecord
import com.nuvio.app.features.watching.application.WatchingState
import com.nuvio.app.features.watching.domain.WatchingCompletedEpisode
import com.nuvio.app.features.watching.domain.WatchingContentRef
import com.nuvio.app.features.watching.domain.WatchingSeriesActionKind
import com.nuvio.app.features.watching.domain.WatchingSeriesPrimaryAction
import com.nuvio.app.features.watching.domain.decideSeriesPrimaryAction
import com.nuvio.app.features.watching.domain.isReleasedBy
import com.nuvio.app.features.watching.domain.latestCompletedSeriesEpisode
import com.nuvio.app.features.watching.domain.nextEpisodeIndexInViewingOrder
import com.nuvio.app.features.watchprogress.WatchProgressEntry

internal fun MetaDetails.sortedPlayableEpisodes(): List<MetaVideo> =
    videos
        .filter { it.season != null || it.episode != null }
        .sortedWith(metaVideoSeasonEpisodeComparator)

internal fun List<MetaVideo>.filterUnavailableFutureSeasons(
    todayIsoDate: String,
): List<MetaVideo> {
    val unavailableSeasons = groupBy { episode -> normalizeSeasonNumber(episode.season) }
        .filter { (seasonNumber, episodes) ->
            if (seasonNumber <= 0) return@filter false
            val firstEpisode = episodes.minWithOrNull(
                compareBy<MetaVideo>({ it.episode ?: Int.MAX_VALUE }, { it.released.orEmpty() }),
            ) ?: return@filter false
            !firstEpisode.isReleasedBy(todayIsoDate)
        }
        .keys

    return if (unavailableSeasons.isEmpty()) {
        this
    } else {
        filter { episode -> normalizeSeasonNumber(episode.season) !in unavailableSeasons }
    }
}

internal fun MetaDetails.firstPlayableEpisode(): MetaVideo? =
    sortedPlayableEpisodes().firstOrNull()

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
): MetaVideo? {
    val sortedEpisodes = sortedPlayableEpisodes()
    val index = nextEpisodeIndexInViewingOrder(
        content = WatchingContentRef(type = type, id = id),
        sortedEpisodes = sortedEpisodes.map(MetaVideo::toDomainReleasedEpisode),
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
        releaseContext = episodeReleaseContext(todayIsoDate),
        showUnairedNextUp = showUnairedNextUp,
    ) ?: return null
    return sortedEpisodes[index]
}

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
): SeriesPrimaryAction? {
    val content = WatchingContentRef(type = type, id = id)
    val effectiveWatchedItems = buildList {
        addAll(watchedItems.filter { it.type.equals(type, ignoreCase = true) && it.id.equals(id, ignoreCase = true) })
        if (watchedKeys.isNotEmpty()) {
            val existingKeys = mapTo(mutableSetOf()) { watchedItemKey(it.type, it.id, it.season, it.episode) }
            videos.forEach { video ->
                val season = video.season ?: return@forEach
                val episode = video.episode ?: return@forEach
                val key = watchedItemKey(type, id, season, episode)
                if (key in existingKeys) return@forEach
                if (WatchingState.isEpisodeWatched(watchedKeys, type, id, video)) {
                    add(WatchedItem(id = id, type = type, season = season, episode = episode, name = "", markedAtEpochMs = 0L))
                }
            }
        }
    }
    return seriesPrimaryAction(
        content = content,
        entries = entries,
        watchedItems = effectiveWatchedItems,
        todayIsoDate = todayIsoDate,
        preferFurthestEpisode = preferFurthestEpisode,
        showUnairedNextUp = showUnairedNextUp,
        allowRewatch = allowRewatch,
    )
}

internal fun MetaDetails.seriesPrimaryAction(
    content: WatchingContentRef,
    entries: List<WatchProgressEntry>,
    watchedItems: List<WatchedItem>,
    todayIsoDate: String,
    preferFurthestEpisode: Boolean = true,
    showUnairedNextUp: Boolean = false,
    allowRewatch: Boolean = false,
): SeriesPrimaryAction? =
    decideSeriesPrimaryAction(
        content = content,
        episodes = videos.filterNot { video ->
            entries.any { entry -> entry.parentMetaId == content.id && entry.parentMetaType.equals(content.type, true) &&
                video.season in entry.excludedNextUpSeasons }
        }.map(MetaVideo::toDomainReleasedEpisode),
        progressRecords = entries.map(WatchProgressEntry::toDomainProgressRecord),
        watchedRecords = watchedItems.map(WatchedItem::toDomainWatchedRecord),
        releaseContext = episodeReleaseContext(todayIsoDate),
        preferFurthestEpisode = preferFurthestEpisode,
        showUnairedNextUp = showUnairedNextUp,
        defaultVideoId = defaultVideoId,
        allowRewatch = allowRewatch,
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

internal data class CompletedSeriesEpisode(
    val seasonNumber: Int,
    val episodeNumber: Int,
    val markedAtEpochMs: Long,
)

internal fun latestCompletedSeriesEpisode(
    parentMetaId: String,
    parentMetaType: String,
    progressEntries: List<WatchProgressEntry>,
    watchedItems: List<WatchedItem>,
): CompletedSeriesEpisode? =
    latestCompletedSeriesEpisode(
        content = WatchingContentRef(type = parentMetaType, id = parentMetaId),
        progressRecords = progressEntries.map(WatchProgressEntry::toDomainProgressRecord),
        watchedRecords = watchedItems.map(WatchedItem::toDomainWatchedRecord),
    )?.toLegacyCompletedEpisode()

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

private fun WatchingCompletedEpisode.toLegacyCompletedEpisode(): CompletedSeriesEpisode =
    CompletedSeriesEpisode(
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
        markedAtEpochMs = markedAtEpochMs,
    )
