package com.nuvio.app.core.build

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppFeaturePolicyTest {
    @Test
    fun windowsFeatures() {
        with(AppFeaturePolicy) {
            assertTrue(pluginsEnabled)
            assertTrue(downloadsEnabled)
            assertFalse(notificationsEnabled)
            assertTrue(supportersContributorsPageEnabled)
            assertTrue(donationActionsEnabled)
            assertTrue(p2pEnabled)
            assertTrue(externalPlayerSupported)
            assertTrue(usenetEnabled)
            assertEquals(TrailerPlaybackMode.IN_APP, trailerPlaybackMode)
            assertTrue(youTubeTrailerPlaybackEnabled)
            assertTrue(heroTrailerPlaybackSupported)
            assertTrue(inAppUpdaterEnabled)
            assertTrue(imdbRatingLogoEnabled)
            assertTrue(customServerConnectionsEnabled)
        }
    }
}
