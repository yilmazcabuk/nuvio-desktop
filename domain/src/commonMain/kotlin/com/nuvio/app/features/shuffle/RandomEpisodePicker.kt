package com.nuvio.app.features.shuffle

import com.nuvio.app.core.time.EpisodeReleaseContext
import com.nuvio.app.features.details.MetaVideo
import com.nuvio.app.features.details.filterUnavailableFutureSeasons
import com.nuvio.app.features.watching.domain.isReleasedBy
import com.nuvio.app.features.watchprogress.WatchProgressEntry

import kotlin.random.Random

class RandomEpisodePicker(
    contentId: String,
    videos: List<MetaVideo>,
    watchedEpisodes: Set<Pair<Int, Int>>,
    episodeProgress: Map<Pair<Int, Int>, WatchProgressEntry>,
    random: Random,
    releaseContext: EpisodeReleaseContext,
) : ShufflePool<MetaVideo>(
    contentId = contentId,
    videos = videos.filter { (it.season ?: 0) > 0 && it.episode != null }
        .filterUnavailableFutureSeasons { isReleasedBy(releaseContext, it.released, it.available) }
        .filter { isReleasedBy(releaseContext, it.released, it.available) },
    watchedKeys = watchedEpisodes + episodeProgress.filterValues { it.isEffectivelyCompleted }.keys,
    position = { (it.season ?: 0) to (it.episode ?: 0) },
    videoIdOf = MetaVideo::id,
    random = random,
)
