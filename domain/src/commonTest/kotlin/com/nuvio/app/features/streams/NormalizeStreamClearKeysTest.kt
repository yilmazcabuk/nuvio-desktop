package com.nuvio.app.features.streams

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NormalizeStreamClearKeysTest {
    @Test
    fun normalizesCaseDropsMalformedPairsAndRemovesDuplicates() {
        val pair = "A".repeat(32) + ":" + "B".repeat(32)
        assertEquals(pair.lowercase(), listOf("invalid", pair, pair.lowercase()).joinToString(";").normalizedStreamClearKeys())
        assertNull("123:xyz".normalizedStreamClearKeys())
        assertNull((null as String?).normalizedStreamClearKeys())
    }
}
