package com.nuvio.app.features.watchprogress

import com.nuvio.app.features.player.PlayerPlaybackSnapshot

data class WatchProgressPlaybackSession(
    val profileId: Int,
    val contentType: String,
    val parentMetaId: String,
    val parentMetaType: String,
    val videoId: String,
    val title: String,
    val logo: String? = null,
    val poster: String? = null,
    val background: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val episodeTitle: String? = null,
    val episodeThumbnail: String? = null,
    val providerName: String? = null,
    val providerAddonId: String? = null,
    val lastStreamTitle: String? = null,
    val lastStreamSubtitle: String? = null,
    val pauseDescription: String? = null,
    val lastSourceUrl: String? = null,
)

fun WatchProgressPlaybackSession.progressAt(
    snapshot: PlayerPlaybackSnapshot,
    parentId: String,
    nowEpochMs: Long,
): WatchProgressEntry? {
    val positionMs = snapshot.positionMs.coerceAtLeast(0L)
    val durationMs = snapshot.durationMs.coerceAtLeast(0L)
    val isCompleted = isWatchProgressComplete(
        positionMs = positionMs,
        durationMs = durationMs,
        isEnded = snapshot.isEnded,
    )
    if (!isCompleted && !shouldStoreWatchProgress(positionMs = positionMs, durationMs = durationMs)) {
        return null
    }
    return WatchProgressEntry(
        contentType = contentType,
        parentMetaId = parentId,
        parentMetaType = parentMetaType,
        videoId = videoId,
        title = title,
        logo = logo,
        poster = poster,
        background = background,
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
        episodeTitle = episodeTitle,
        episodeThumbnail = episodeThumbnail,
        lastPositionMs = if (isCompleted && durationMs > 0L) durationMs else positionMs,
        durationMs = durationMs,
        lastUpdatedEpochMs = nowEpochMs,
        providerName = providerName,
        providerAddonId = providerAddonId,
        lastStreamTitle = lastStreamTitle,
        lastStreamSubtitle = lastStreamSubtitle,
        pauseDescription = pauseDescription,
        lastSourceUrl = lastSourceUrl,
        isCompleted = isCompleted,
    ).normalizedCompletion()
}
