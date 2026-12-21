package com.nuvio.app.features.p2p

import kotlinx.coroutines.withTimeoutOrNull

const val P2pMetadataTimeoutMs = 60_000L

suspend fun <T : Any> withP2pMetadataTimeout(block: suspend () -> T): T =
    withTimeoutOrNull(P2pMetadataTimeoutMs) { block() }
        ?: throw P2pStreamingException("Torrent metadata did not arrive in time")
