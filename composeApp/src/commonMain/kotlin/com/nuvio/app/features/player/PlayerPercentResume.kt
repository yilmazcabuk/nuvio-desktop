package com.nuvio.app.features.player

import com.nuvio.app.features.watchprogress.WatchProgressEntry

private fun WatchProgressEntry.playerResume() =
    PlayerResume(trackingProviderId, lastPositionMs, normalizedProgressPercent)

internal val WatchProgressEntry.playerResumePositionMs: Long
    get() = playerResume().positionMs

internal fun WatchProgressEntry?.percentOnlyResumeFraction(positionMs: Long): Float? =
    this?.playerResume()?.fractionForLaunch(positionMs)
