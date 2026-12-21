package com.nuvio.app.core.build

import com.nuvio.app.core.build.AppDistribution.ANDROID_FULL
import com.nuvio.app.core.build.AppDistribution.APP_STORE
import com.nuvio.app.core.build.AppDistribution.DESKTOP
import com.nuvio.app.core.build.AppDistribution.IOS_FULL
import com.nuvio.app.core.build.AppDistribution.PLAY_STORE
import kotlin.test.Test
import kotlin.test.assertEquals

class DistributionFeaturesTest {
    @Test
    fun eachDistributionKeepsItsFeatureSet() {
        val enabled = mapOf(
            DistributionFeatures::pluginsEnabled to setOf(ANDROID_FULL, DESKTOP, IOS_FULL),
            DistributionFeatures::downloadsEnabled to setOf(ANDROID_FULL, PLAY_STORE, DESKTOP, IOS_FULL, APP_STORE),
            DistributionFeatures::notificationsEnabled to setOf(ANDROID_FULL, PLAY_STORE, IOS_FULL, APP_STORE),
            DistributionFeatures::supportersContributorsPageEnabled to setOf(ANDROID_FULL, PLAY_STORE, DESKTOP, IOS_FULL),
            DistributionFeatures::donationActionsEnabled to setOf(ANDROID_FULL, DESKTOP, IOS_FULL),
            DistributionFeatures::donationProgressEnabled to setOf(PLAY_STORE, APP_STORE),
            DistributionFeatures::accountDeletionEnabled to setOf(PLAY_STORE, APP_STORE),
            DistributionFeatures::personalMediaAddonCopyEnabled to setOf(APP_STORE),
            DistributionFeatures::p2pEnabled to setOf(ANDROID_FULL, PLAY_STORE, DESKTOP, IOS_FULL),
            DistributionFeatures::externalPlayerSupported to setOf(ANDROID_FULL, PLAY_STORE, DESKTOP, IOS_FULL, APP_STORE),
            DistributionFeatures::usenetEnabled to setOf(ANDROID_FULL, PLAY_STORE, DESKTOP, IOS_FULL),
            DistributionFeatures::youTubeTrailerPlaybackEnabled to setOf(ANDROID_FULL, DESKTOP, IOS_FULL),
            DistributionFeatures::heroTrailerPlaybackSupported to setOf(ANDROID_FULL, PLAY_STORE, DESKTOP),
            DistributionFeatures::inAppUpdaterEnabled to setOf(ANDROID_FULL, DESKTOP),
            DistributionFeatures::imdbRatingLogoEnabled to setOf(ANDROID_FULL, DESKTOP, IOS_FULL),
            DistributionFeatures::mediaPlaybackForegroundServiceEnabled to setOf(ANDROID_FULL),
            DistributionFeatures::downloadForegroundServiceEnabled to setOf(ANDROID_FULL),
            DistributionFeatures::customServerConnectionsEnabled to setOf(ANDROID_FULL, DESKTOP, IOS_FULL),
        )
        for (distribution in AppDistribution.entries) {
            val policy = DistributionFeatures(distribution)
            assertEquals(TrailerPlaybackMode.IN_APP, policy.trailerPlaybackMode)
            for ((feature, distributions) in enabled) {
                assertEquals(distribution in distributions, feature.get(policy), "$distribution " + feature.name)
            }
        }
    }
}
