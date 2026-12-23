package com.nuvio.app.core.build

import com.nuvio.app.core.build.AppDistribution.ANDROID_FULL
import com.nuvio.app.core.build.AppDistribution.DESKTOP
import com.nuvio.app.core.build.AppDistribution.IOS_FULL
import kotlin.test.Test
import kotlin.test.assertEquals

class DistributionFeaturesTest {
    @Test
    fun eachDistributionKeepsItsFeatureSet() {
        val enabled = mapOf(
            DistributionFeatures::pluginsEnabled to setOf(ANDROID_FULL, DESKTOP, IOS_FULL),
            DistributionFeatures::downloadsEnabled to setOf(ANDROID_FULL, DESKTOP, IOS_FULL),
            DistributionFeatures::notificationsEnabled to setOf(ANDROID_FULL, IOS_FULL),
            DistributionFeatures::supportersContributorsPageEnabled to setOf(ANDROID_FULL, DESKTOP, IOS_FULL),
            DistributionFeatures::donationActionsEnabled to setOf(ANDROID_FULL, DESKTOP, IOS_FULL),
            DistributionFeatures::p2pEnabled to setOf(ANDROID_FULL, DESKTOP, IOS_FULL),
            DistributionFeatures::externalPlayerSupported to setOf(ANDROID_FULL, DESKTOP, IOS_FULL),
            DistributionFeatures::usenetEnabled to setOf(ANDROID_FULL, DESKTOP, IOS_FULL),
            DistributionFeatures::youTubeTrailerPlaybackEnabled to setOf(ANDROID_FULL, DESKTOP, IOS_FULL),
            DistributionFeatures::heroTrailerPlaybackSupported to setOf(ANDROID_FULL, DESKTOP),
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
