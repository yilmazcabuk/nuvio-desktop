package com.nuvio.app.features.player

import com.nuvio.app.features.tracking.TrackingScrobbleAction
import com.nuvio.app.features.tracking.TrackingScrobbleEvent
import com.nuvio.app.features.watchprogress.WatchProgressPlaybackSession

class RecordExternalPlayback(
    private val activeProfileId: () -> Int,
    private val save: (WatchProgressPlaybackSession, PlayerPlaybackSnapshot) -> Unit,
    private val notifyAddon: suspend (WatchProgressPlaybackSession, TrackingScrobbleAction, Long, Long) -> Unit,
    private val scrobble: suspend (Int, TrackingScrobbleAction, TrackingScrobbleEvent) -> Unit,
    private val scrobbleSeek: suspend (Int, TrackingScrobbleAction, TrackingScrobbleEvent) -> Unit,
) {
    suspend fun recordExternalPlaybackProgress(
        result: ExternalPlaybackResult,
        fallbackSession: WatchProgressPlaybackSession?,
    ) {
        val session = result.playbackSession ?: fallbackSession ?: return
        val snapshot = result.progressSnapshot() ?: return
        save(session, snapshot)
        val durationMs = result.durationMs
        if (durationMs != null && durationMs > 0L) {
            sendExternalPlaybackEvent(
                session = session,
                action = TrackingScrobbleAction.STOP,
                positionMs = if (result.endedByUser) result.positionMs else durationMs,
                durationMs = durationMs,
            )
        }
    }

    suspend fun sendExternalPlaybackEvent(
        session: WatchProgressPlaybackSession,
        action: TrackingScrobbleAction,
        positionMs: Long,
        durationMs: Long,
        seek: Boolean = false,
    ) {
        if (session.profileId != activeProfileId() || durationMs <= 0L) return
        if (!seek) {
            notifyAddon(session, action, positionMs, durationMs)
        }
        val event = session.externalTrackingEvent(positionMs, durationMs) ?: return
        if (seek) {
            scrobbleSeek(session.profileId, action, event)
        } else {
            scrobble(session.profileId, action, event)
        }
    }
}
