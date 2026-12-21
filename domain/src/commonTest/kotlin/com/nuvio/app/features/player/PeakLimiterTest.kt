package com.nuvio.app.features.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PeakLimiterTest {
    @Test
    fun gainDropsInstantlyAndHoldsBeforeRelease() {
        val limiter = PeakLimiter(ceiling = 0.5f, holdMs = 2f, releaseMs = 4f)
        limiter.configure(1000)
        assertEquals(0.5f, limiter.gainFor(1f))
        assertEquals(0.5f, limiter.gainFor(0f))
        assertEquals(0.5f, limiter.gainFor(0f))
        assertTrue(limiter.gainFor(0f) > 0.5f)
        limiter.reset()
        assertEquals(1f, limiter.gainFor(0f))
    }
}
