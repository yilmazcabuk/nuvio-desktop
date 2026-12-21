package com.nuvio.app.features.player

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FractionResumeHoldTest {
    @Test
    fun `snapshot stays loading while the hold is active`() {
        val ready = PlayerPlaybackSnapshot(isLoading = false, isPlaying = true)
        val hold = FractionResumeHold(0.4f)

        assertTrue(ready.withFractionResumeHold(hold).isLoading)

        hold.fraction = null
        assertFalse(ready.withFractionResumeHold(hold).isLoading)
    }
}
