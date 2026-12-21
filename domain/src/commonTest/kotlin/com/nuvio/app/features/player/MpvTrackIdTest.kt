package com.nuvio.app.features.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MpvTrackIdTest {
    @Test
    fun prefersLogicalIndexThenPositionAndOnlyFallsBackForExistingTracks() {
        val indices = listOf(2, 5, 5)
        val ids = listOf("14", "unknown", "21")
        fun resolve(index: Int, fallback: Boolean = false) =
            resolveMpvTrackId(index, ids.size, indices::get, ids::get, fallback)
        assertEquals(14, resolve(2))
        assertEquals(21, resolve(5))
        assertEquals(14, resolve(0))
        assertNull(resolve(1))
        assertEquals(2, resolve(1, fallback = true))
        assertNull(resolve(7, fallback = true))
    }
}
