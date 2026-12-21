package com.nuvio.app.features.autosync

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SubtitleByteParsingTest {
    @Test
    fun utf8ByteOrderMarkIsRemovedWithinTheRequestedRange() {
        val detector = SubtitleCharsetDetection({ false }) { _, _, _, _, _ -> null }
        val bytes = byteArrayOf(0, -17, -69, -65, 65, 66, 67)
        assertEquals("AB", detector.decode(bytes, offset = 1, length = 5))
    }

    @Test
    fun utf16ByteOrderMarkSelectsDecoderAndSkipsTheMarker() {
        val detector = SubtitleCharsetDetection({ false }) { _, offset, length, encoding, strict ->
            assertEquals(2, offset)
            assertEquals(2, length)
            assertEquals("UTF-16BE", encoding)
            assertEquals(false, strict)
            "A"
        }
        assertEquals("A", detector.decode(byteArrayOf(-2, -1, 0, 65)))
    }

    @Test
    fun timestampScalingTruncatesTowardZeroAndSaturatesOverflow() {
        assertEquals(-3L, Mp4SubtitleSampleTables.scaleLargeTimestamp(-10, 1, 3))
        assertEquals(Long.MAX_VALUE, Mp4SubtitleSampleTables.scaleLargeTimestamp(Long.MAX_VALUE, 2, 1))
        assertNull(Mp4SubtitleSampleTables.parse(byteArrayOf(1, 2, 3)))
    }
}
