package com.nuvio.app.features.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SubtitleRtlRepairTest {
    private val repair = object : SubtitleRtlRepair() {
        override fun strongRtlDirection(cp: Int): Boolean? = when (cp) {
            in 0x0590..0x05ff, in 0xfb50..0xfefe -> true
            0x1e900 -> null
            else -> false
        }

        override fun singleCharPresentationReplacement(cp: Int, width: Int) = ""
    }

    @Test
    fun supplementaryRtlCodePointsAndEmojiKeepTheirSurrogatesTogether() {
        val adlam = "\uD83A\uDD00"
        val emoji = "\uD83D\uDE00"
        assertTrue(repair.containsStrongRtl(adlam))
        assertFalse(repair.containsStrongRtl(emoji))
        val profile = SubtitleRtlRepair.Profile(reorder = SubtitleRtlRepair.ReorderMode.FULLY_VISUAL)
        assertEquals("\u202B\u200F$emoji$adlam\u202C", repair.fixLine(adlam + emoji, profile))
    }

    @Test
    fun sessionResetsClassificationBetweenTracks() {
        val session = repair.TextSession()
        session.fixText(".שלום\n?מה קורה")
        assertEquals(SubtitleRtlRepair.ReorderMode.MIXED_BOUNDARY, session.profile.reorder)
        session.fixText("!תראה\n:אמרתי לך")
        assertEquals(SubtitleRtlRepair.ReorderMode.BOUNDARY_SWAPPED, session.profile.reorder)
        session.reset()
        assertEquals(SubtitleRtlRepair.ReorderMode.LOGICAL, session.profile.reorder)
        assertEquals(0, session.sampleCount)
    }
}
