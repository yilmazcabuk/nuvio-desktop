package com.nuvio.app.features.shuffle

import kotlin.random.Random

enum class ShuffleSurface { DETAIL, HOME, PLAYBACK }

/** Tracks a shuffle cycle over released, numbered episodes. */
open class ShufflePool<T : Any>(
    private val contentId: String,
    videos: List<T>,
    private val watchedKeys: Set<Pair<Int, Int>>,
    private val position: (T) -> Pair<Int, Int>,
    val videoIdOf: (T) -> String,
    private val random: Random,
) {
    private val episodes = videos.filter { video ->
        val (season, episode) = position(video)
        season > 0 && episode > 0 && videoIdOf(video).isNotBlank()
    }.distinctBy(position).distinctBy(videoIdOf)
    private val unwatchedEpisodes = episodes.filterNot { isWatched(it) }
    private val shownIds = mutableSetOf<String>()
    private var lastPickedId: String? = null

    fun count(includeWatched: Boolean): Int = candidates(includeWatched).size

    fun isWatched(episode: T): Boolean = (position(episode)) in watchedKeys

    fun find(videoId: String, includeWatched: Boolean, current: Pair<Int, Int>? = null): T? =
        candidates(includeWatched).firstOrNull { videoIdOf(it) == videoId && position(it) != current }

    fun inheritHistoryFrom(previous: ShufflePool<T>?) {
        if (previous == null || previous.contentId != contentId) return
        shownIds.addAll(previous.shownIds)
        lastPickedId = previous.lastPickedId
    }

    fun recordPlayed(current: Pair<Int, Int>) {
        episodes.firstOrNull { position(it) == current }?.let { shownIds.add(videoIdOf(it)) }
    }

    fun pick(
        includeWatched: Boolean,
        current: Pair<Int, Int>? = null,
        consumeSelection: Boolean = true
    ): T? {
        val candidates = candidates(includeWatched).filterNot { position(it) == current }
        if (candidates.isEmpty()) return null
        val unseen = candidates.filterNot { videoIdOf(it) in shownIds }
        val pool = unseen.ifEmpty {
            if (consumeSelection) shownIds.removeAll(candidates.map { videoIdOf(it) }.toSet()) else shownIds.clear()
            candidates.filterNot { videoIdOf(it) == lastPickedId }.ifEmpty { candidates }
        }
        return pool.random(random).also {
            if (consumeSelection) shownIds.add(videoIdOf(it))
            lastPickedId = videoIdOf(it)
        }
    }

    private fun candidates(includeWatched: Boolean): List<T> =
        if (includeWatched) episodes else unwatchedEpisodes
}
