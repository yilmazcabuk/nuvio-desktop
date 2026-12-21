package com.nuvio.app.features.home

import com.nuvio.app.features.details.MetaVideo
import com.nuvio.app.features.shuffle.EpisodeShuffle
import com.nuvio.app.features.shuffle.EpisodeShuffleProfile
import com.nuvio.app.features.shuffle.ShuffleSurface
import com.nuvio.app.features.shuffle.shuffleEpisodeProgress
import com.nuvio.app.features.shuffle.watchedShuffleEpisodes
import com.nuvio.app.features.watching.application.WatchStatus
import com.nuvio.app.features.watchprogress.ContinueWatchingItem
import com.nuvio.app.features.watchprogress.WatchProgressEntry

fun projectHomeShuffle(
    items: List<ContinueWatchingItem>,
    profileId: Int,
    profile: EpisodeShuffleProfile,
    progress: List<WatchProgressEntry>,
    watchedKeys: Set<String>,
    shuffle: EpisodeShuffle,
    visit: Long,
    videos: (String) -> List<MetaVideo>?,
    status: WatchStatus,
    subtitle: (Int?, Int?, String?) -> String,
): List<ContinueWatchingItem> {
    val resumable = items.filter {
        !it.isNextUp && profile.settings(it.parentMetaId, it.parentMetaType).enabled
    }.groupBy { it.parentMetaId }.mapValues { (_, entries) ->
        entries.maxBy { item -> progress.filter { it.parentMetaId == item.parentMetaId &&
            it.seasonNumber == item.seasonNumber && it.episodeNumber == item.episodeNumber }
            .maxOfOrNull { it.lastUpdatedEpochMs } ?: 0L }
    }
    return items.mapNotNull { item ->
        val settings = profile.settings(item.parentMetaId, item.parentMetaType)
        if (!settings.enabled) return@mapNotNull item
        val resume = resumable[item.parentMetaId]
        if (resume != null) return@mapNotNull item.takeIf { it == resume }?.copy(shufflePlayback = true)
        val catalogue = videos(item.parentMetaId) ?: return@mapNotNull null
        val watched = watchedShuffleEpisodes(item.parentMetaId, item.parentMetaType, catalogue, watchedKeys, status)
        val episodeProgress = shuffleEpisodeProgress(item.parentMetaId, progress)
        val selected = shuffle.select(
            profileId, item.parentMetaId, catalogue, settings.includeWatched,
            watched, episodeProgress, ShuffleSurface.HOME, visit = visit,
        ) ?: return@mapNotNull null
        item.copy(
            videoId = selected.id, seasonNumber = selected.season, episodeNumber = selected.episode,
            episodeTitle = selected.title, episodeThumbnail = selected.thumbnail,
            pauseDescription = selected.overview, imageUrl = selected.thumbnail ?: item.background ?: item.poster,
            subtitle = subtitle(selected.season, selected.episode, selected.title),
            released = selected.released, shufflePlayback = true,
            isWatched = (selected.season to selected.episode) in watched ||
                episodeProgress[selected.season to selected.episode]?.isEffectivelyCompleted == true,
            isReleaseAlert = false, isNewSeasonRelease = false,
        )
    }.distinctBy { if (it.shufflePlayback) it.parentMetaId else "${it.parentMetaId}:${it.videoId}" }
}
