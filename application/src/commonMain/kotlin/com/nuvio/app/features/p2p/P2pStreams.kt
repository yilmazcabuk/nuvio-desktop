package com.nuvio.app.features.p2p

import kotlinx.coroutines.flow.StateFlow

interface P2pStreams {
    val state: StateFlow<P2pStreamingState>
    val cacheState: StateFlow<P2pCacheUiState>
    suspend fun startStream(request: P2pStreamRequest): String
    suspend fun clearCache(): P2pCacheClearResult
    fun stopStream()
    fun shutdown()
    suspend fun openDownloadStream(request: P2pStreamRequest): P2pDownloadStream
    suspend fun downloadStreamStats(streamId: String): P2pDownloadStreamStats?
    suspend fun closeDownloadStream(streamId: String)
}

/** A prepared route belongs to a single engine until stop is called. */
data class P2pRoute(val id: String, val url: String, val fileIndex: Int, val fileSize: Long)

interface P2pEngine {
    suspend fun addMagnet(uri: String): String
    suspend fun prepare(torrentId: String, request: P2pStreamRequest): P2pRoute
    suspend fun prepareDownload(torrentId: String, request: P2pStreamRequest): P2pDownloadStream
    suspend fun downloadStats(streamId: String): P2pDownloadStreamStats?
    suspend fun stop(streamId: String)
    suspend fun reclaimCache()
    suspend fun close()
    fun stats(): P2pAggregateStats
    suspend fun routeStats(route: P2pRoute): P2pRouteStats?
    suspend fun observe(events: P2pEngineEvents)
}

interface P2pEngineEvents {
    fun cache(used: Long, protectedBytes: Long)
    suspend fun torrentError(requestId: Long, torrentId: String?, message: String?)
    suspend fun streamStopped(requestId: Long, streamId: String?, message: String?)
}
