package com.nuvio.app.features.streams

enum class StreamLinkReuse { DIRECT, RELEASE, NONE }

/** The Usenet engine and media server issue session URLs. Only a release can be reopened. */
fun streamLinkReuse(engineUrl: Boolean, serverStream: Boolean): StreamLinkReuse = when {
    engineUrl -> StreamLinkReuse.RELEASE
    serverStream -> StreamLinkReuse.NONE
    else -> StreamLinkReuse.DIRECT
}

fun isReusableStreamLink(
    nowMs: Long,
    cachedAtMs: Long,
    maxAgeMs: Long,
    url: String,
    infoHash: String?,
    nzbUrl: String?,
): Boolean = maxAgeMs > 0L && cachedAtMs > 0L && nowMs - cachedAtMs <= maxAgeMs &&
    (url.isNotBlank() || !infoHash.isNullOrBlank() || !nzbUrl.isNullOrBlank())
