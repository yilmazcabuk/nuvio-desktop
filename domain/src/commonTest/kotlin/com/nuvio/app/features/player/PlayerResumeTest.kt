package com.nuvio.app.features.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlayerResumeTest {
    @Test
    fun `fraction starts only when there is no start position`() {
        assertEquals(0.4f, 0.4f.resumeStartFraction(0L))
        assertNull(0.4f.resumeStartFraction(120_000L))
    }

    @Test
    fun `fraction outside the title is ignored`() {
        assertNull(null.resumeStartFraction(0L))
        assertNull(0f.resumeStartFraction(0L))
        assertNull(1f.resumeStartFraction(0L))
    }

    @Test
    fun runtimeBasedPositionsOnlyBecomeFractionsForTheOriginalLaunch() {
        for (provider in listOf("mdblist", "simkl")) {
            val resume = PlayerResume(provider, 20_000L, 40f)
            assertEquals(0L, resume.positionMs)
            assertEquals(0.4f, resume.fractionForLaunch(20_000L))
            assertNull(resume.fractionForLaunch(10_000L))
        }
        val local = PlayerResume(null, 20_000L, 40f)
        assertEquals(20_000L, local.positionMs)
        assertNull(local.fractionForLaunch(20_000L))
        assertEquals(20_000L, PlayerResume("simkl", 20_000L, null).positionMs)
    }
}
