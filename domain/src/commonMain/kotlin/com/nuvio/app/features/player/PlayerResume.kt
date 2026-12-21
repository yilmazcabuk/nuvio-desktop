package com.nuvio.app.features.player

import com.nuvio.app.features.tracking.TrackingProviderId

/**
 * MDBList and Simkl calculate positions from the provider's runtime.
 * Use the percentage to seek once the player knows the file's actual duration.
 */
class PlayerResume(
    providerId: String?,
    private val lastPositionMs: Long,
    private val progressPercent: Float?,
) {
    private val percentOnly = (progressPercent ?: 0f) > 0f &&
        (providerId == TrackingProviderId.MDBLIST.storageId || providerId == TrackingProviderId.SIMKL.storageId)

    val positionMs: Long get() = if (percentOnly) 0L else lastPositionMs.coerceAtLeast(0L)

    fun fractionForLaunch(positionMs: Long): Float? {
        if (!percentOnly || positionMs <= 0L || positionMs != lastPositionMs) return null
        return progressPercent?.let { (it / 100f).coerceIn(0f, 1f) }
    }
}

fun Float?.resumeStartFraction(startPositionMs: Long): Float? =
    this?.takeIf { startPositionMs <= 0L && it > 0f && it < 1f }
