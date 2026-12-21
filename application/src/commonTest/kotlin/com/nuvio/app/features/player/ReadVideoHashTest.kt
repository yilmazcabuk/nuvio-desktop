package com.nuvio.app.features.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ReadVideoHashTest {
    @Test
    fun readsOnlyTheHeadAndTailOfSupportedStreams() {
        val reads = mutableListOf<Pair<Long, Int>>()
        val result = readVideoHash(262144L) { offset, length ->
            reads.add(offset to length)
            ByteArray(length)
        }
        assertEquals(listOf(0L to 65536, 196608L to 65536), reads)
        assertEquals("0000000000040000" to 262144L, result)
    }

    @Test
    fun missingSizeAndShortReadsStopBeforeTheSecondRequest() {
        assertNull(readVideoHash(null) { _, _ -> error("Missing length") })
        assertNull(readVideoHash(131071) { _, _ -> error("Stream too small") })
        assertNull(readVideoHash(131072) { offset, _ ->
            assertEquals(0L, offset)
            ByteArray(200)
        })
    }
}
