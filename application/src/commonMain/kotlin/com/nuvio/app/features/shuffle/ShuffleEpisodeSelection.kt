package com.nuvio.app.features.shuffle

import com.nuvio.app.features.details.MetaDetails
import com.nuvio.app.features.details.MetaVideo
import com.nuvio.app.features.watching.application.WatchStatus
import com.nuvio.app.features.watchprogress.WatchProgressEntry

fun watchedShuffleEpisodes(
    contentId: String,
    contentType: String,
    videos: List<MetaVideo>,
    watchedKeys: Set<String>,
    status: WatchStatus,
): Set<Pair<Int, Int>> = videos.mapNotNull { video ->
    val season = video.season ?: return@mapNotNull null
    val episode = video.episode ?: return@mapNotNull null
    (season to episode).takeIf {
        status.isEpisodeWatched(watchedKeys, contentType, contentId, video)
    }
}.toSet()

fun MetaDetails.resumableShuffleEpisode(entries: List<WatchProgressEntry>): WatchProgressEntry? =
    entries.filter {
        it.parentMetaId == id && it.seasonNumber != null && it.episodeNumber != null &&
            it.videoId.isNotBlank() && !it.isEffectivelyCompleted &&
            (it.lastPositionMs > 0 || it.progressFraction > 0)
    }.maxByOrNull { it.lastUpdatedEpochMs }
