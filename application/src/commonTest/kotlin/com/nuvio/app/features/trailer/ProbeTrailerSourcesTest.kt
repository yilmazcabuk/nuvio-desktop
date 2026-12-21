package com.nuvio.app.features.trailer

import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ProbeTrailerSourcesTest {
    @Test
    fun probesSkipFailuresAndRespectTheDeadline() = runTest {
        val urls = listOf("first", "second")
        assertEquals("second", firstReachableTrailer(urls, 100) { it == "second" })
        assertNull(firstReachableTrailer(urls, 100) { false })
        assertEquals("first", probeTrailerInOrder(urls, 100) {
            if (it == "first") delay(10)
            true
        })
    }
}
