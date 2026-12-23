package com.nuvio.app.core.build

enum class AppDistribution { ANDROID_FULL, DESKTOP, IOS_FULL }

enum class TrailerPlaybackMode { IN_APP, EXTERNAL }

open class DistributionFeatures(distribution: AppDistribution) {
    private val ios = distribution == AppDistribution.IOS_FULL

    val pluginsEnabled = true
    val downloadsEnabled = true
    val notificationsEnabled = distribution != AppDistribution.DESKTOP
    val supportersContributorsPageEnabled = true
    val donationActionsEnabled = true
    val p2pEnabled = true
    val externalPlayerSupported = true
    val usenetEnabled = true
    val trailerPlaybackMode = TrailerPlaybackMode.IN_APP
    val youTubeTrailerPlaybackEnabled = true
    val heroTrailerPlaybackSupported = !ios
    val inAppUpdaterEnabled = !ios
    val imdbRatingLogoEnabled = true
    val mediaPlaybackForegroundServiceEnabled = distribution == AppDistribution.ANDROID_FULL
    val downloadForegroundServiceEnabled = distribution == AppDistribution.ANDROID_FULL
    val customServerConnectionsEnabled = true
}
