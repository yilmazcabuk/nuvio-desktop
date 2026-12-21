package com.nuvio.app.features.player

import kotlin.io.encoding.Base64

/** Probe the second segment first so healthy streams never need a second request. */
fun prepareHlsPlaylist(playlist: String, fetchHead: (uri: String) -> ByteArray?): String? {
    val segments = HlsParameterSetInit.eligibleSegmentUris(playlist) ?: return null
    val second = fetchHead(segments[1])?.let(HlsParameterSetInit::scanSegmentHead) ?: return null
    if (!second.reachedFirstSlice || second.hasParameterSets) return null
    val first = fetchHead(segments[0])?.let(HlsParameterSetInit::scanSegmentHead) ?: return null
    if (!first.hasParameterSets || first.videoPid != second.videoPid) return null
    val init = HlsParameterSetInit.buildInitSegment(first) ?: return null
    return HlsParameterSetInit.insertInitSegment(playlist, "data:video/mp2t;base64," + Base64.encode(init))
}
