package com.nuvio.app.features.trailer

/** Prefer a separate video track, falling back to a reachable variant or progressive stream. */
suspend fun TrailerCandidates.selectWithOptionalAudio(
    probe: suspend (String) -> String?,
): TrailerPlaybackSource? {
    val separate = video?.url?.let { probe(it) }
    val combined = combinedUrl(useVariant = true)?.let { probe(it) }
    val selected = separate ?: combined ?: return null
    val sound = if (separate.isNullOrBlank()) null else audio?.url?.let { probe(it) }
    return TrailerPlaybackSource(selected, sound)
}

/** A transport with its own URL fallback only needs to probe the preferred source. */
suspend fun TrailerCandidates.selectPreferredStreams(
    resolve: suspend (String) -> String,
): TrailerPlaybackSource? {
    val selected = video?.url ?: combinedUrl() ?: return null
    return TrailerPlaybackSource(resolve(selected), audio?.url?.let { resolve(it) })
}

data class PairedTrailerSelection(
    val source: TrailerPlaybackSource,
    val usedCombined: Boolean,
)

/** A complete pair wins over the combined stream. Keep video alone as a last resort. */
suspend fun TrailerCandidates.selectPairedStreams(
    alwaysPreferSeparate: Boolean,
    probe: suspend (String) -> String?,
    onVideoBlocked: () -> Unit = {},
    onAudioBlocked: () -> Unit = {},
): PairedTrailerSelection? {
    val trySeparate = !preferManifestPlayback(alwaysPreferSeparate)
    val picture = if (trySeparate) video?.url?.let { probe(it) } else null
    if (trySeparate && video != null && picture == null) onVideoBlocked()
    val sound = if (picture.isNullOrBlank()) null else audio?.url?.let { probe(it) }
    if (picture != null && audio != null && sound == null) onAudioBlocked()
    if (picture != null && sound != null) {
        return PairedTrailerSelection(TrailerPlaybackSource(picture, sound), usedCombined = false)
    }
    val combined = combinedUrl()?.let { probe(it) }
    return PairedTrailerSelection(
        TrailerPlaybackSource(combined ?: picture ?: return null),
        usedCombined = combined != null,
    )
}
