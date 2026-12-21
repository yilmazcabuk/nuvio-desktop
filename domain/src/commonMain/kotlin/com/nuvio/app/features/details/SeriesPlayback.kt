package com.nuvio.app.features.details

import com.nuvio.app.core.time.EpisodeReleaseContext
import com.nuvio.app.features.watched.WatchedItem
import com.nuvio.app.features.watched.watchedItemKey
import com.nuvio.app.features.watching.adapters.toDomainProgressRecord
import com.nuvio.app.features.watching.adapters.toDomainReleasedEpisode
import com.nuvio.app.features.watching.adapters.toDomainWatchedRecord
import com.nuvio.app.features.watching.domain.WatchingCompletedEpisode
import com.nuvio.app.features.watching.domain.WatchingContentRef
import com.nuvio.app.features.watching.domain.WatchingSeriesPrimaryAction
import com.nuvio.app.features.watching.domain.decideSeriesPrimaryAction
import com.nuvio.app.features.watching.domain.latestCompletedSeriesEpisode
import com.nuvio.app.features.watching.domain.nextEpisodeIndexInViewingOrder
import com.nuvio.app.features.watchprogress.WatchProgressEntry

fun MetaDetails.nextEpisodeAfter(
    seasonNumber: Int?,
    episodeNumber: Int?,
    releaseContext: EpisodeReleaseContext,
    showUnairedNextUp: Boolean,
): MetaVideo? {
    val sortedEpisodes = sortedPlayableEpisodes()
    val index = nextEpisodeIndexInViewingOrder(
        content = WatchingContentRef(type = type, id = id),
        sortedEpisodes = sortedEpisodes.map(MetaVideo::toDomainReleasedEpisode),
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
        releaseContext = releaseContext,
        showUnairedNextUp = showUnairedNextUp,
    ) ?: return null
    return sortedEpisodes[index]
}

fun MetaDetails.resolveSeriesAction(
    entries: List<WatchProgressEntry>,
    watchedItems: List<WatchedItem>,
    releaseContext: EpisodeReleaseContext,
    preferFurthestEpisode: Boolean = true,
    showUnairedNextUp: Boolean = false,
    watchedKeys: Set<String> = emptySet(),
    watched: (Set<String>, String, String, MetaVideo) -> Boolean,
    allowRewatch: Boolean = false,
): WatchingSeriesPrimaryAction? {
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
                if (watched(watchedKeys, type, id, video)) {
                    add(WatchedItem(id = id, type = type, season = season, episode = episode, name = "", markedAtEpochMs = 0L))
                }
            }
        }
    }
    return resolveSeriesAction(
        content = content,
        entries = entries,
        watchedItems = effectiveWatchedItems,
        releaseContext = releaseContext,
        preferFurthestEpisode = preferFurthestEpisode,
        showUnairedNextUp = showUnairedNextUp,
        allowRewatch = allowRewatch,
    )
}

fun MetaDetails.resolveSeriesAction(
    content: WatchingContentRef,
    entries: List<WatchProgressEntry>,
    watchedItems: List<WatchedItem>,
    releaseContext: EpisodeReleaseContext,
    preferFurthestEpisode: Boolean = true,
    showUnairedNextUp: Boolean = false,
    allowRewatch: Boolean = false,
): WatchingSeriesPrimaryAction? =
    decideSeriesPrimaryAction(
        content = content,
        episodes = videos.filterNot { video ->
            entries.any { entry -> entry.parentMetaId == content.id && entry.parentMetaType.equals(content.type, true) &&
                video.season in entry.excludedNextUpSeasons }
        }.map(MetaVideo::toDomainReleasedEpisode),
        progressRecords = entries.map(WatchProgressEntry::toDomainProgressRecord),
        watchedRecords = watchedItems.map(WatchedItem::toDomainWatchedRecord),
        releaseContext = releaseContext,
        preferFurthestEpisode = preferFurthestEpisode,
        showUnairedNextUp = showUnairedNextUp,
        defaultVideoId = defaultVideoId,
        allowRewatch = allowRewatch,
    )

data class CompletedSeriesEpisode(
    val seasonNumber: Int,
    val episodeNumber: Int,
    val markedAtEpochMs: Long,
)

fun latestCompletedSeriesEpisode(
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

private fun WatchingCompletedEpisode.toLegacyCompletedEpisode(): CompletedSeriesEpisode =
    CompletedSeriesEpisode(
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
        markedAtEpochMs = markedAtEpochMs,
    )
