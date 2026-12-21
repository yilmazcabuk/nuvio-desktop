package com.nuvio.app.features.p2p

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal actual val platformTorrentStreams: P2pStreams = object : P2pStreams {
    private val _state = MutableStateFlow<P2pStreamingState>(P2pStreamingState.Idle)
    override val state: StateFlow<P2pStreamingState> = _state.asStateFlow()
    private val _cacheState = MutableStateFlow(P2pCacheUiState())
    override val cacheState: StateFlow<P2pCacheUiState> = _cacheState.asStateFlow()

    override suspend fun startStream(request: P2pStreamRequest): String {
        val message = "P2P streaming is not available on this platform"
        _state.value = P2pStreamingState.Error(message)
        throw P2pStreamingException(message)
    }

    override suspend fun clearCache(): P2pCacheClearResult =
        P2pCacheClearResult(reclaimedBytes = 0L, remainingBytes = 0L, protectedBytes = 0L)

    override fun stopStream() {
        _state.value = P2pStreamingState.Idle
    }

    override fun shutdown() {
        _state.value = P2pStreamingState.Idle
    }

    override suspend fun openDownloadStream(request: P2pStreamRequest): P2pDownloadStream =
        throw P2pStreamingException("P2P streaming is not available on this platform")

    override suspend fun downloadStreamStats(streamId: String): P2pDownloadStreamStats? = null

    override suspend fun closeDownloadStream(streamId: String) = Unit
}
