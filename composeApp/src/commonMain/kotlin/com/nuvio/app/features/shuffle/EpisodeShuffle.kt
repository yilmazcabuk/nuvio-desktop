package com.nuvio.app.features.shuffle

import com.nuvio.app.features.details.MetaVideo
import com.nuvio.app.features.watchprogress.WatchProgressEntry
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.serialization.Serializable

@Serializable
internal data class EpisodeShuffleSettings(
    val enabled: Boolean = false,
    val includeWatched: Boolean = false
)

internal class EpisodeShuffle {
    private val sessions = ShuffleSessions<MetaVideo>()
    private val lock = SynchronizedObject()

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
    ): MetaVideo? = synchronized(lock) {
        sessions.select(
            profileId, contentId, RandomEpisodePicker(contentId, videos, watched, progress),
            includeWatched, surface, current, visit, preferredVideoId,
        )
    }

    fun clear() = synchronized(lock) { sessions.clear() }

    fun clearSelection(profileId: Int, contentId: String, surface: ShuffleSurface) = synchronized(lock) {
        sessions.clearSelection(profileId, contentId, surface)
    }
}
