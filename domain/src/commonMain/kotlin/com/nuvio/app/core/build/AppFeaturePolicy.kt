package com.nuvio.app.core.build

enum class TrailerPlaybackMode { IN_APP, EXTERNAL }

object AppFeaturePolicy {
    const val pluginsEnabled = true
    const val downloadsEnabled = true
    const val notificationsEnabled = false
    const val supportersContributorsPageEnabled = true
    const val donationActionsEnabled = true
    const val p2pEnabled = true
    const val externalPlayerSupported = true
    const val usenetEnabled = true
    val trailerPlaybackMode = TrailerPlaybackMode.IN_APP
    const val youTubeTrailerPlaybackEnabled = true
    const val heroTrailerPlaybackSupported = true
    const val inAppUpdaterEnabled = true
    const val imdbRatingLogoEnabled = true
    const val customServerConnectionsEnabled = true
}
