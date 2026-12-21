package com.nuvio.app.features.player

import com.nuvio.app.features.addons.AddonEventDispatcher
import com.nuvio.app.features.addons.AddonPlayerAction
import com.nuvio.app.features.addons.AddonPlayerEventTarget
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.tracking.TrackingScrobbleAction
import com.nuvio.app.features.tracking.TrackingScrobbleCoordinator
import com.nuvio.app.features.watchprogress.WatchProgressPlaybackSession
import com.nuvio.app.features.watchprogress.WatchProgressRepository

internal fun PlayerLaunch.externalPlaybackSession(): WatchProgressPlaybackSession = WatchProgressPlaybackSession(
    profileId = profileId,
    contentType = contentType ?: parentMetaType,
    parentMetaId = parentMetaId,
    parentMetaType = parentMetaType,
    videoId = videoId ?: parentMetaId,
    title = title,
    logo = logo,
    poster = poster,
    background = background,
    seasonNumber = seasonNumber,
    episodeNumber = episodeNumber,
    episodeTitle = episodeTitle,
    episodeThumbnail = episodeThumbnail,
    providerName = providerName,
    providerAddonId = providerAddonId,
    lastStreamTitle = streamTitle,
    lastStreamSubtitle = streamSubtitle,
    pauseDescription = pauseDescription,
    lastSourceUrl = sourceUrl,
)

private val playback = RecordExternalPlayback(
    activeProfileId = { ProfileRepository.activeProfileId },
    save = { session, snapshot -> WatchProgressRepository.upsertPlaybackProgress(session, snapshot) },
    notifyAddon = { session, action, positionMs, durationMs ->
        AddonEventDispatcher.player(
            target = AddonPlayerEventTarget(type = session.contentType, videoId = session.videoId),
            action = when (action) {
                TrackingScrobbleAction.START -> AddonPlayerAction.START
                TrackingScrobbleAction.PAUSE -> AddonPlayerAction.PAUSE
                TrackingScrobbleAction.STOP -> AddonPlayerAction.STOP
            },
            currentTimeMs = positionMs,
            durationMs = durationMs,
        )
    },
    scrobble = TrackingScrobbleCoordinator::scrobble,
    scrobbleSeek = TrackingScrobbleCoordinator::scrobbleSeek,
)

internal suspend fun recordExternalPlaybackProgress(
    result: ExternalPlaybackResult,
    fallbackSession: WatchProgressPlaybackSession?,
) = playback.recordExternalPlaybackProgress(result, fallbackSession)

internal suspend fun sendExternalPlaybackEvent(
    session: WatchProgressPlaybackSession,
    action: TrackingScrobbleAction,
    positionMs: Long,
    durationMs: Long,
    seek: Boolean = false,
) = playback.sendExternalPlaybackEvent(session, action, positionMs, durationMs, seek)
