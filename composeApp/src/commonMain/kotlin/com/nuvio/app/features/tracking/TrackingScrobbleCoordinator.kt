package com.nuvio.app.features.tracking

import co.touchlab.kermit.Logger
import com.nuvio.app.features.profiles.ProfileRepository

object TrackingScrobbleCoordinator {
    private val log = Logger.withTag("TrackingScrobble")
    private val send = ScrobblePlayback(
        activeProfileId = { ProfileRepository.activeProfileId },
        providers = {
            TrackingProviderRegistry.ensureLoaded()
            TrackingProviderRegistry.connectedScrobblers()
        },
    )

    suspend fun scrobble(
        profileId: Int,
        action: TrackingScrobbleAction,
        event: TrackingScrobbleEvent,
    ) = dispatch(profileId, action, event, onSeek = false)

    suspend fun scrobbleSeek(
        profileId: Int,
        action: TrackingScrobbleAction,
        event: TrackingScrobbleEvent,
    ) = dispatch(profileId, action, event, onSeek = true)

    private suspend fun dispatch(
        profileId: Int,
        action: TrackingScrobbleAction,
        event: TrackingScrobbleEvent,
        onSeek: Boolean,
    ): List<TrackingScrobbleFailure> {
        val failures = send(profileId, action, event, onSeek)
        val operation = if (onSeek) "seek scrobble" else "scrobble"
        failures.forEach { failure ->
            log.w(failure.cause) { "${failure.providerId.storageId} $operation ${action.wireValue} failed" }
        }
        return failures
    }
}
