package com.nuvio.app.features.player

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class HlsParameterSetInitTest {
    @Test
    fun parameterSetsSurvivePacketBoundariesAndPadding() {
        val pat = packet(0, 0x00, 13, 0, 1, 0xc1, 0, 0, 0, 1, 0xf0, 0)
        val pmt = packet(0x1000, 0x02, 18, 0, 1, 0xc1, 0, 0, 0xe1, 0, 0xf0, 0, 0x1b, 0xe1, 0, 0xf0, 0)
        val sps = byteArrayOf(0x67) + ByteArray(215) { 7 }
        val pps = byteArrayOf(0x68, 1, 2)
        val head = HlsParameterSetInit.SegmentHead(pat, pmt, 0x100, sps, pps, true)
        val init = assertNotNull(HlsParameterSetInit.buildInitSegment(head))
        assertEquals(188 * 5, init.size)
        // A coded slice terminates the final parameter set.
        val slice = byteArrayOf(0x47, 1, 0, 0x12, 0, 0, 1, 0x65) + ByteArray(180)
        val parsed = assertNotNull(HlsParameterSetInit.scanSegmentHead(init + slice))
        assertTrue(parsed.reachedFirstSlice)
        assertContentEquals(sps, parsed.sps)
        assertContentEquals(pps, parsed.pps)
    }

    private fun packet(pid: Int, table: Int, size: Int, vararg payload: Int): ByteArray {
        val header = byteArrayOf(0x47, (0x40 or (pid shr 8)).toByte(), pid.toByte(), 0x10, 0)
        return (header + byteArrayOf(table.toByte(), 0xb0.toByte(), size.toByte()) +
            ByteArray(payload.size) { payload[it].toByte() }).copyOf(188)
    }
}
