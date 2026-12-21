package com.nuvio.app.features.shuffle

import com.nuvio.app.features.details.MetaVideo
import com.nuvio.app.features.watchprogress.WatchProgressEntry
import com.nuvio.app.core.sync.TransitionLock
import com.nuvio.app.core.time.EpisodeReleaseContext
import kotlin.random.Random

class EpisodeShuffle(
    private val lock: TransitionLock,
    private val random: Random,
    private val releaseContext: () -> EpisodeReleaseContext,
) {
    private val sessions = ShuffleSessions<MetaVideo>()

    fun select(
        profileId: Int,
        contentId: String,
        videos: List<MetaVideo>,
        includeWatched: Boolean,
        watched: Set<Pair<Int, Int>> = emptySet(),
        progress: Map<Pair<Int, Int>, WatchProgressEntry> = emptyMap(),
        surface: ShuffleSurface,
        current: Pair<Int, Int>? = null,
        visit: Long = 0,
        preferredVideoId: String? = null
    ): MetaVideo? = lock.locked {
        sessions.select(
            profileId, contentId, RandomEpisodePicker(contentId, videos, watched, progress, random, releaseContext()),
            includeWatched, surface, current, visit, preferredVideoId,
        )
    }

    fun clear() = lock.locked { sessions.clear() }

    fun clearSelection(profileId: Int, contentId: String, surface: ShuffleSurface) = lock.locked {
        sessions.clearSelection(profileId, contentId, surface)
    }
}
