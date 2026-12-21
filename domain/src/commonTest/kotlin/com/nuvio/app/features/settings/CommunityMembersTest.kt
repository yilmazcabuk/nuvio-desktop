package com.nuvio.app.features.settings

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CommunityMembersTest {
    @Test
    fun contributorsRequireANameAndPositiveCount() {
        assertNull(communityContributor("", null, null, 1))
        assertNull(communityContributor("abc", null, null, 0))
        assertEquals(CommunityContributor("abc", null, "url", 3), communityContributor(" abc ", "", " url ", 3))
        assertEquals("SUPPORTER", communitySupporter("abc", "", " ", null)?.membershipLevel)
    }

    @Test
    fun theGoalIsNotCompleteUntilItReachesOneHundredPercent() {
        assertNull(donationProgress(Double.NaN))
        assertEquals(0, donationProgress(-1.0)?.progressPercent)
        assertEquals(99, donationProgress(99.8)?.progressPercent)
        assertEquals(100, donationProgress(101.0)?.progressPercent)
    }
}
