package com.nuvio.app.features.p2p

data class P2pCacheUiState(
    val usedBytes: Long = 0L,
    val protectedBytes: Long = 0L,
    val isClearing: Boolean = false,
    val hasMeasurement: Boolean = false,
)

data class P2pCacheClearResult(
    val reclaimedBytes: Long,
    val remainingBytes: Long,
    val protectedBytes: Long,
)

data class P2pEngineConfiguration(
    val uploadEnabled: Boolean,
    val torrentProfile: P2pTorrentProfile,
    val cacheSize: P2pCacheSize,
)

data class P2pAggregateStats(
    val peers: Int,
    val seeds: Int,
    val downloadSpeed: Long,
    val uploadSpeed: Long,
    val payloadDownloaded: Long,
    val diskUsed: Long,
    val diskProtected: Long,
    val diskReclaimed: Long,
)

data class P2pRouteStats(
    val bufferProgress: Float,
    val totalProgress: Float,
    val verified: Long,
    val delivered: Long,
)

fun P2pAggregateStats.streaming(
    url: String,
    baseline: Long,
    route: P2pRouteStats?,
    previous: P2pStreamingState.Streaming? = null,
) = P2pStreamingState.Streaming(
    localUrl = url,
    downloadSpeed = downloadSpeed,
    uploadSpeed = uploadSpeed,
    peers = peers,
    seeds = seeds,
    bufferProgress = route?.bufferProgress ?: previous?.bufferProgress ?: 0f,
    totalProgress = route?.totalProgress ?: previous?.totalProgress ?: 0f,
    downloadedBytes = (payloadDownloaded - baseline).coerceAtLeast(0L),
    verifiedBytes = route?.verified ?: previous?.verifiedBytes ?: 0L,
    deliveredBytes = route?.delivered ?: previous?.deliveredBytes ?: 0L,
)

fun P2pAggregateStats.clearedSince(before: P2pAggregateStats) = P2pCacheClearResult(
    reclaimedBytes = (diskReclaimed - before.diskReclaimed).coerceAtLeast(0L),
    remainingBytes = diskUsed,
    protectedBytes = diskProtected,
)

fun requireIdleP2pCache(state: P2pStreamingState, downloading: Boolean) {
    check(state !is P2pStreamingState.Streaming && state !is P2pStreamingState.Connecting) {
        "Torrent cache cannot be cleared during active playback"
    }
    check(!downloading) { "Torrent cache cannot be cleared while torrents are downloading" }
}

fun unexpectedStreamStopError(
    requestId: Long,
    eventStreamId: String?,
    currentStreamId: String?,
    message: String?,
    fallbackMessage: String,
): P2pStreamingState.Error? {
    if (requestId != 0L || currentStreamId == null || eventStreamId != currentStreamId) {
        return null
    }
    return P2pStreamingState.Error(message?.trim()?.takeIf(String::isNotEmpty) ?: fallbackMessage)
}

fun unexpectedTorrentError(
    requestId: Long,
    eventTorrentId: String?,
    currentTorrentId: String?,
    message: String?,
    fallbackMessage: String,
): P2pStreamingState.Error? {
    if (requestId != 0L ||
        eventTorrentId == null ||
        currentTorrentId == null ||
        eventTorrentId != currentTorrentId
    ) {
        return null
    }
    return P2pStreamingState.Error(message?.trim()?.takeIf(String::isNotEmpty) ?: fallbackMessage)
}
