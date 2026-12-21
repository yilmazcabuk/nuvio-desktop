package com.nuvio.app.features.player

import com.nuvio.app.features.streams.StreamSubtitle
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal fun encodeExternalSubtitlesForBridge(subtitles: List<StreamSubtitle>): String? {
    if (subtitles.isEmpty()) return null
    return runCatching {
        Json.encodeToString(subtitles)
    }.getOrNull()
}

internal fun encodePlaybackHeadersForBridge(headers: Map<String, String>): String? {
    val sanitized = sanitizePlaybackHeaders(headers)
    if (sanitized.isEmpty()) {
        return null
    }
    return runCatching {
        Json.encodeToString(sanitized)
    }.getOrNull()
}
