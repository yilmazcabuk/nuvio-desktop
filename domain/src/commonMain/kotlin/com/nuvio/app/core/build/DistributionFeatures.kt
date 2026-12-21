package com.nuvio.app.core.build

enum class AppDistribution { ANDROID_FULL, PLAY_STORE, DESKTOP, IOS_FULL, APP_STORE }

enum class TrailerPlaybackMode { IN_APP, EXTERNAL }

open class DistributionFeatures(distribution: AppDistribution) {
    private val full = distribution != AppDistribution.PLAY_STORE && distribution != AppDistribution.APP_STORE
    private val ios = distribution == AppDistribution.IOS_FULL || distribution == AppDistribution.APP_STORE

    val pluginsEnabled = full
    val downloadsEnabled = true
    val notificationsEnabled = distribution != AppDistribution.DESKTOP
    val supportersContributorsPageEnabled = distribution != AppDistribution.APP_STORE
    val donationActionsEnabled = full
    val donationProgressEnabled = !full
    val accountDeletionEnabled = !full
    val personalMediaAddonCopyEnabled = distribution == AppDistribution.APP_STORE
    val p2pEnabled = distribution != AppDistribution.APP_STORE
    val externalPlayerSupported = true
    val usenetEnabled = distribution != AppDistribution.APP_STORE
    val trailerPlaybackMode = TrailerPlaybackMode.IN_APP
    val youTubeTrailerPlaybackEnabled = full
    val heroTrailerPlaybackSupported = !ios
    val inAppUpdaterEnabled = full && !ios
    val imdbRatingLogoEnabled = full
    val mediaPlaybackForegroundServiceEnabled = distribution == AppDistribution.ANDROID_FULL
    val downloadForegroundServiceEnabled = distribution == AppDistribution.ANDROID_FULL
    val customServerConnectionsEnabled = full
}
