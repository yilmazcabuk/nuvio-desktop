package com.nuvio.app.features.home

import com.nuvio.app.core.time.EpisodeReleaseContext
import com.nuvio.app.features.details.MetaDetails
import com.nuvio.app.features.details.MetaVideo
import com.nuvio.app.features.details.resolveSeriesAction
import com.nuvio.app.features.watched.WatchedItem
import com.nuvio.app.features.watched.episodePlaybackId
import com.nuvio.app.features.watched.watchedItemKey
import com.nuvio.app.features.watching.adapters.toDomainProgressRecord
import com.nuvio.app.features.watching.adapters.toDomainWatchedRecord
import com.nuvio.app.features.watching.application.resolveSeriesCompletions
import com.nuvio.app.features.watchprogress.ContinueWatchingItem
import com.nuvio.app.features.watchprogress.WatchProgressEntry
import com.nuvio.app.features.watchprogress.shouldUseAsCompletedSeedForContinueWatching
import kotlinx.coroutines.CancellationException

fun buildHomeNextUpSeedCandidates(
    progressEntries: List<WatchProgressEntry>,
    watchedItems: List<WatchedItem>,
    providerOwnsCompletedHistory: Boolean,
    preferFurthestEpisode: Boolean,
    nowEpochMs: Long,
    shouldUseProgressSeed: (WatchProgressEntry, Long) -> Boolean = { entry, _ ->
        entry.shouldUseAsCompletedSeedForContinueWatching()
    },
    isContentHidden: (String) -> Boolean = { false },
): List<CompletedSeriesCandidate> {
    val hiddenByContentId = HashMap<String, Boolean>()
    val isHidden = { contentId: String -> hiddenByContentId.getOrPut(contentId) { isContentHidden(contentId) } }
    val progressSeeds = progressEntries
        .asSequence()
        .filterNot { entry -> isHidden(entry.parentMetaId) }
        .filter { entry ->
            isHomeNextUpEpisode(entry.parentMetaType, entry.parentMetaId, entry.seasonNumber, entry.episodeNumber)
        }
        .filter { entry -> shouldUseProgressSeed(entry, nowEpochMs) }
        .toList()
    val watchedSeeds = if (providerOwnsCompletedHistory) {
        emptyList()
    } else {
        watchedItems.filter { item ->
            !isHidden(item.id) && isHomeNextUpEpisode(item.type, item.id, item.season, item.episode)
        }
    }

    val completions = resolveSeriesCompletions(
        progressRecords = progressSeeds.map { it.normalizedCompletion().toDomainProgressRecord() },
        watchedRecords = watchedSeeds.map(WatchedItem::toDomainWatchedRecord),
        preferFurthestEpisode = preferFurthestEpisode,
    )
    return homeNextUpCandidates(completions)
}

suspend fun resolveNextUpCandidate(
    completedEntry: CompletedSeriesCandidate,
    watchProgressEntries: List<WatchProgressEntry>,
    watchedItems: List<WatchedItem>,
    cachedFallbackItem: ContinueWatchingItem?,
    releaseContext: EpisodeReleaseContext,
    preferFurthestEpisode: Boolean,
    showUnairedNextUp: Boolean,
    dismissedNextUpKeys: Set<String>,
    providerOwnsCompletedHistory: Boolean,
    fetch: suspend (String, String) -> MetaDetails?,
    prepare: suspend (List<WatchProgressEntry>, String) -> List<WatchProgressEntry>,
    reconcile: (MetaDetails, (MetaVideo) -> Boolean, (MetaVideo) -> Boolean) -> Unit,
    nextUp: (WatchProgressEntry, MetaVideo) -> ContinueWatchingItem,
    parseRelease: (String?) -> Long?,
): NextUpResolution<Pair<Long, ContinueWatchingItem>> {
    val contentId = completedEntry.content.id
    val meta = try {
        fetch(completedEntry.content.type, contentId)
    } catch (error: Throwable) {
        if (error is CancellationException) throw error
        null
    }
    if (meta == null) {
        return NextUpResolution.Transient
    }

    val resolvedProgressEntries = prepare(watchProgressEntries, contentId)
    val resolvedWatchedItems = watchedItems
    val resolvedWatchedKeys = resolvedWatchedItems.mapTo(linkedSetOf()) { item ->
        watchedItemKey(item.type, item.id, item.season, item.episode)
    }

    if (!providerOwnsCompletedHistory) {
        reconcile(
            meta,
            { episode ->
                watchedItemKey(meta.type, meta.id, episode.season, episode.episode) in resolvedWatchedKeys
            },
            { episode ->
                val playbackId = meta.episodePlaybackId(episode)
                resolvedProgressEntries.any { entry ->
                    entry.videoId == playbackId && entry.isEffectivelyCompleted
                }
            },
        )
    }

    val action = meta.resolveSeriesAction(
        content = completedEntry.content,
        entries = resolvedProgressEntries,
        watchedItems = resolvedWatchedItems,
        releaseContext = releaseContext,
        preferFurthestEpisode = preferFurthestEpisode,
        showUnairedNextUp = showUnairedNextUp,
    )
    if (action == null) {
        return NextUpResolution.None
    }
    if (action.resumePositionMs != null) {
        return NextUpResolution.None
    }

    val nextEpisode = meta.videoForSeriesAction(action)
    if (nextEpisode == null) {
        return NextUpResolution.None
    }
    val metadataDecision = classifyHomeNextUpCandidateMetadata(
        freshItem = nextUp(completedEntry.toContinueWatchingSeed(meta), nextEpisode),
        cachedFallbackItem = cachedFallbackItem,
        dismissedNextUpKeys = dismissedNextUpKeys,
    )
    val item = metadataDecision.item
    if (metadataDecision.outcome == HomeNextUpCandidateMetadataOutcome.Dismissed) {
        return NextUpResolution.None
    }
    if (metadataDecision.outcome == HomeNextUpCandidateMetadataOutcome.Transient) {
        return NextUpResolution.Transient
    }

    val sortTimestamp = if (item.isReleaseAlert) {
        parseRelease(item.released) ?: completedEntry.markedAtEpochMs
    } else {
        completedEntry.markedAtEpochMs
    }
    return NextUpResolution.Found(sortTimestamp to item)
}
