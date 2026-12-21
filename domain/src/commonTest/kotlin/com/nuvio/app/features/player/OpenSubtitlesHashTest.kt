package com.nuvio.app.features.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OpenSubtitlesHashTest {
    @Test
    fun wordsAreLittleEndianAndOverflowWrapsAt64Bits() {
        val head = ByteArray(65536)
        val tail = ByteArray(65536)
        head[0] = 1
        tail[1] = 2
        assertEquals("0000000000020201", OpenSubtitlesHash.calculate(131072, head, tail))
        head[7] = 0x80.toByte()
        assertEquals("8000000000020201", OpenSubtitlesHash.calculate(131072, head, tail))
        tail[7] = 0x80.toByte()
        assertEquals("0000000000020201", OpenSubtitlesHash.calculate(131072, head, tail))
        assertNull(OpenSubtitlesHash.calculate(131072, head, ByteArray(100)))
    }
}
