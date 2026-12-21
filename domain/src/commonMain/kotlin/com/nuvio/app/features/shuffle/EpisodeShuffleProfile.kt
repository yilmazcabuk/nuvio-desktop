package com.nuvio.app.features.shuffle

import com.nuvio.app.features.watchprogress.WatchProgressEntry

data class EpisodeShuffleSettings(
    val enabled: Boolean = false,
    val includeWatched: Boolean = false
)

data class EpisodeShuffleProfile(
    val available: Boolean = false,
    val shows: Map<String, EpisodeShuffleSettings> = emptyMap(),
) {
    fun settings(contentId: String, contentType: String): EpisodeShuffleSettings {
        val saved = shows[contentId] ?: EpisodeShuffleSettings()
        return saved.copy(enabled = saved.enabled && available &&
            contentType.lowercase() in setOf("series", "tv", "show", "tvshow"))
    }
}

fun shuffleEpisodeProgress(
    contentId: String,
    entries: Collection<WatchProgressEntry>,
): Map<Pair<Int, Int>, WatchProgressEntry> = entries
    .filter { it.parentMetaId == contentId && it.seasonNumber != null && it.episodeNumber != null }
    .groupBy { it.seasonNumber!! to it.episodeNumber!! }
    .mapValues { (_, progress) -> progress.maxBy { it.lastUpdatedEpochMs } }
