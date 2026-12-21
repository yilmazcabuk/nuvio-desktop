package com.nuvio.app.features.watching.application

import com.nuvio.app.core.media.isEpisodicType
import com.nuvio.app.core.time.episodeReleaseContext
import com.nuvio.app.features.details.MetaDetails
import com.nuvio.app.features.details.MetaDetailsRepository
import com.nuvio.app.features.details.MetaVideo
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.watched.WatchedItem
import com.nuvio.app.features.watched.WatchedRepository
import com.nuvio.app.features.watched.episodePlaybackId
import com.nuvio.app.features.watched.releasedMainSeasonEpisodes
import com.nuvio.app.features.watched.toEpisodeWatchedItem
import com.nuvio.app.features.watched.toSeriesWatchedItem
import com.nuvio.app.features.watched.toWatchedItem
import com.nuvio.app.features.cloud.CloudLibraryContentType
import com.nuvio.app.features.watchprogress.ContinueWatchingItem
import com.nuvio.app.features.watchprogress.CurrentDateProvider
import com.nuvio.app.features.watchprogress.WatchProgressEntry
import com.nuvio.app.features.watchprogress.WatchProgressRepository
import com.nuvio.app.features.watching.domain.canMarkContinueWatching
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

object WatchingActions {
    private val actions = EditWatchHistory(
        history = RepositoryWatchHistory,
        series = CatalogWatchSeries,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    )

    suspend fun togglePosterWatched(preview: MetaPreview) =
        actions.togglePoster(preview.toWatchedItem(markedAtEpochMs = 0L))

    fun toggleEpisodeWatched(meta: MetaDetails, episode: MetaVideo, isCurrentlyWatched: Boolean) =
        toggleEpisodesWatched(meta, listOf(episode), isCurrentlyWatched)

    fun togglePreviousEpisodesWatched(
        meta: MetaDetails,
        episodes: Collection<MetaVideo>,
        areCurrentlyWatched: Boolean,
    ) {
        toggleEpisodesWatched(
            meta = meta,
            episodes = episodes,
            areCurrentlyWatched = areCurrentlyWatched,
        )
    }

    fun toggleSeasonWatched(
        meta: MetaDetails,
        episodes: Collection<MetaVideo>,
        areCurrentlyWatched: Boolean,
    ) {
        toggleEpisodesWatched(
            meta = meta,
            episodes = episodes,
            areCurrentlyWatched = areCurrentlyWatched,
        )
    }

    fun reconcileSeriesWatchedState(
        meta: MetaDetails,
        todayIsoDate: String = CurrentDateProvider.todayIsoDate(),
    ) {
        if (!meta.type.isEpisodicType()) return

        WatchedRepository.reconcileSeriesWatchedState(
            meta = meta,
            todayIsoDate = todayIsoDate,
            isEpisodeCompleted = { episode ->
                WatchProgressRepository.progressForVideo(
                    videoId = meta.episodePlaybackId(episode),
                    parentMetaId = meta.id,
                    seasonNumber = episode.season,
                    episodeNumber = episode.episode,
                )?.isCompleted == true
            },
        )
    }

    fun onProgressEntryUpdated(entry: WatchProgressEntry, syncRemote: Boolean = true) =
        actions.onProgress(entry.isCompleted, syncRemote) {
            WatchedItem(
                id = entry.parentMetaId,
                type = entry.parentMetaType,
                name = entry.title,
                poster = entry.poster,
                season = entry.seasonNumber,
                episode = entry.episodeNumber,
                markedAtEpochMs = entry.lastUpdatedEpochMs,
            )
        }

    fun markContinueWatchingWatched(item: ContinueWatchingItem) {
        if (item.canMarkWatched()) actions.markContinueWatching(item.toWatchedItem(), item.videoId)
    }

    private fun toggleEpisodesWatched(
        meta: MetaDetails,
        episodes: Collection<MetaVideo>,
        areCurrentlyWatched: Boolean,
    ) = actions.toggleEpisodes(meta, episodes.map(meta::watchableEpisode), areCurrentlyWatched)
}

private fun MetaDetails.watchableEpisode(video: MetaVideo) =
    WatchableEpisode(toEpisodeWatchedItem(video), episodePlaybackId(video))

private object RepositoryWatchHistory : WatchHistoryPort<WatchedItem> {
    override fun toggle(item: WatchedItem) = WatchedRepository.toggleWatched(item)

    override fun isWatched(item: WatchedItem) = WatchedRepository.isWatched(item.id, item.type)

    override fun isFullyWatched(item: WatchedItem) = WatchedRepository.isFullyWatchedSeries(item.id, item.type)

    override fun setFullyWatched(item: WatchedItem, watched: Boolean) =
        WatchedRepository.updateFullyWatchedSeries(item.id, item.type, watched)

    override fun setWatched(items: List<WatchedItem>, watched: Boolean) {
        if (watched) WatchedRepository.markWatched(items) else WatchedRepository.unmarkWatched(items)
    }

    override fun clearProgress(parentId: String, playbackIds: List<String>) =
        WatchProgressRepository.clearProgress(videoIds = playbackIds, parentMetaId = parentId)

    override fun recordCompletion(item: WatchedItem, syncRemote: Boolean) =
        WatchedRepository.markWatchedFromPlaybackCompletion(item, syncRemote)
}

private object CatalogWatchSeries : WatchSeriesPort<WatchedItem, MetaDetails> {
    override suspend fun fetch(item: WatchedItem) = MetaDetailsRepository.fetch(type = item.type, id = item.id)

    override fun releasedItems(metadata: MetaDetails) = SeriesWatchItems(
        series = metadata.toSeriesWatchedItem(),
        episodes = metadata.releasedMainSeasonEpisodes(CurrentDateProvider.todayIsoDate()).map(metadata::watchableEpisode),
    )

    override fun reconcile(metadata: MetaDetails) = WatchingActions.reconcileSeriesWatchedState(metadata)
}

/** Cloud files have no catalog entry to track, and unreleased episodes cannot be watched yet. */
internal fun ContinueWatchingItem.canMarkWatched(
    todayIsoDate: String = CurrentDateProvider.todayIsoDate(),
): Boolean =
    canMarkContinueWatching(
        isCloudFile = parentMetaType.equals(CloudLibraryContentType, ignoreCase = true),
        isNextUp = isNextUp,
        releasedDate = released,
        releaseContext = episodeReleaseContext(todayIsoDate),
    )

/** Same shape as the details screen builds, so tracker sync takes the same path. */
internal fun ContinueWatchingItem.toWatchedItem(markedAtEpochMs: Long = 0L): WatchedItem =
    WatchedItem(
        id = parentMetaId,
        type = parentMetaType,
        name = episodeTitle?.takeIf { it.isNotBlank() } ?: title,
        poster = episodeThumbnail ?: background ?: poster,
        season = seasonNumber,
        episode = episodeNumber,
        videoId = videoId,
        markedAtEpochMs = markedAtEpochMs,
    )
