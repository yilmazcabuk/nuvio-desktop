package com.nuvio.app.features.watchprogress

import com.nuvio.app.features.tracking.WatchProgressSource

data class WatchProgressUiState(
    val source: WatchProgressSource = WatchProgressSource.NUVIO_SYNC,
    val entries: List<WatchProgressEntry> = emptyList(),
    val hiddenContentIds: Set<String> = emptySet(),
    val hasLoadedRemoteProgress: Boolean = false,
) {
    val byProgressKey: Map<String, WatchProgressEntry>
        get() = entries.newestByProgressKey()

    /** Secondary compatibility lookup; multiple server rows may share a video id. */
    val byVideoId: Map<String, WatchProgressEntry>
        get() = entries
            .groupBy(WatchProgressEntry::videoId)
            .mapNotNull { (videoId, candidates) ->
                candidates.resolveProgressForVideo(videoId)?.let { entry -> videoId to entry }
            }
            .toMap()

    fun byVideoIdForContent(parentMetaId: String): Map<String, WatchProgressEntry> =
        entries
            .filter { entry -> entry.parentMetaId == parentMetaId }
            .groupBy(WatchProgressEntry::videoId)
            .mapValues { (_, candidates) -> candidates.maxWith(watchProgressEntryFreshnessComparator) }

    fun progressForVideo(
        videoId: String,
        parentMetaId: String? = null,
        seasonNumber: Int? = null,
        episodeNumber: Int? = null,
    ): WatchProgressEntry? = entries.resolveProgressForVideo(
        videoId = videoId,
        parentMetaId = parentMetaId,
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
    )

    val continueWatchingEntries: List<WatchProgressEntry>
        get() = entries.continueWatchingEntries(limit = ContinueWatchingLimit)
}
