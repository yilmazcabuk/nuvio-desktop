package com.nuvio.app.features.downloads

import com.nuvio.app.features.p2p.P2pStreamingEngine

internal suspend fun <T> transferFromTorrentStream(
    item: DownloadItem,
    source: DownloadTorrentSource,
    partialBytes: () -> Long,
    transfer: suspend (streamUrl: String) -> T,
): T = transferTorrent(
    item.id,
    source,
    partialBytes,
    open = P2pStreamingEngine::openDownloadStream,
    stats = P2pStreamingEngine::downloadStreamStats,
    close = P2pStreamingEngine::closeDownloadStream,
    transfer = transfer,
)
