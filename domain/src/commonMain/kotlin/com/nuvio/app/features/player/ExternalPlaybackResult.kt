package com.nuvio.app.features.player

import com.nuvio.app.features.tracking.TrackingScrobbleEvent
import com.nuvio.app.features.tracking.buildTrackingMediaReference
import com.nuvio.app.features.watching.domain.isShortPlaceholderDuration
import com.nuvio.app.features.watchprogress.WatchProgressPlaybackSession

/**
 * Common playback result from an external player.
 * Mirrors ExternalPlayerResultParser.PlaybackResult but lives in commonMain.
 */
data class ExternalPlaybackResult(
    val positionMs: Long,
    val durationMs: Long?,
    val endedByUser: Boolean,
    val playbackSession: WatchProgressPlaybackSession? = null,
    val callbackId: String? = null,
)

fun ExternalPlaybackResult.progressSnapshot(): PlayerPlaybackSnapshot? {
    // Some players report completion without a position.
    if (positionMs <= 0L && endedByUser) return null
    if (durationMs != null && isShortPlaceholderDuration(durationMs)) return null
    return PlayerPlaybackSnapshot(
        isLoading = false,
        isPlaying = false,
        isEnded = !endedByUser,
        durationMs = durationMs ?: 0L,
        positionMs = positionMs,
    )
}

fun WatchProgressPlaybackSession.externalTrackingEvent(positionMs: Long, durationMs: Long): TrackingScrobbleEvent? {
    if (durationMs <= 0L) return null
    val media = buildTrackingMediaReference(
        contentType = parentMetaType,
        parentMetaId = parentMetaId,
        videoId = videoId,
        title = title,
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
        episodeTitle = episodeTitle,
    )
    if (!media.hasResolvableIdentity) return null
    return TrackingScrobbleEvent(
        media = media,
        progressPercent = (positionMs.toDouble() / durationMs * 100).coerceIn(0.0, 100.0),
    )
}
