package com.nuvio.app.features.trailer.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

class TrailerFrameSizeTest {
    @Test
    fun `first frame renders immediately and equivalent scaled sizes reuse buffers`() {
        assertNull(trailerFrameSize(null, 1, 1, 0L))
        val initial = assertNotNull(trailerFrameSize(null, 3840, 2160, 0L))
        assertEquals(1920, initial.width)
        assertEquals(1080, initial.height)
        assertEquals(0L, initial.resizeDelayNanos(hasBuffers = false, now = 0L))
        assertSame(initial, trailerFrameSize(initial, 2560, 1440, 10L))
        assertSame(initial, trailerFrameSize(initial, 0, 0, 20L))
    }

    @Test
    fun `only a new target restarts the resize delay`() {
        val first = assertNotNull(trailerFrameSize(null, 1024, 640, 0L))
        val next = assertNotNull(trailerFrameSize(first, 1100, 640, 100_000_000L))
        assertEquals(100_000_000L, next.resizeDelayNanos(true, 120_000_000L))
        assertSame(next, trailerFrameSize(next, 1100, 640, 200_000_000L))
        assertEquals(0L, next.resizeDelayNanos(true, 220_000_000L))
    }
}
