package com.nuvio.app.features.usenet

import com.nuvio.app.features.streams.StreamItem

fun StreamItem.fallbackKey(): FallbackKey {
    val playbackUrl = url
    val headers = behaviorHints.proxyHeaders?.request.orEmpty()
    return when {
        !nzbUrl.isNullOrBlank() -> FallbackKey("nzb:$nzbUrl", fileIdx, fileMustInclude, headers, nzbServers.sorted())
        !playbackUrl.isNullOrBlank() -> FallbackKey(playbackUrl, headers = headers)
        else -> FallbackKey("torrent:${infoHash?.lowercase().orEmpty()}", fileIdx, behaviorHints.filename)
    }
}
