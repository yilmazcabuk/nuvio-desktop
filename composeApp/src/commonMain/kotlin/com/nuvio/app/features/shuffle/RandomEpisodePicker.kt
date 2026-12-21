package com.nuvio.app.features.shuffle

import com.nuvio.app.features.details.MetaVideo
import com.nuvio.app.features.details.filterUnavailableFutureSeasons
import com.nuvio.app.features.details.isReleasedBy
import com.nuvio.app.features.watchprogress.WatchProgressEntry
import com.nuvio.app.features.watchprogress.CurrentDateProvider

import kotlin.random.Random

internal class RandomEpisodePicker(
    contentId: String,
    videos: List<MetaVideo>,
    watchedEpisodes: Set<Pair<Int, Int>>,
    episodeProgress: Map<Pair<Int, Int>, WatchProgressEntry>,
    random: Random = Random.Default,
    todayIsoDate: String = CurrentDateProvider.todayIsoDate()
) : ShufflePool<MetaVideo>(
    contentId = contentId,
    videos = videos.filter { (it.season ?: 0) > 0 && it.episode != null }
        .filterUnavailableFutureSeasons(todayIsoDate)
        .filter { it.isReleasedBy(todayIsoDate) },
    watchedKeys = watchedEpisodes + episodeProgress.filterValues { it.isEffectivelyCompleted }.keys,
    position = { (it.season ?: 0) to (it.episode ?: 0) },
    videoIdOf = MetaVideo::id,
    random = random,
)
