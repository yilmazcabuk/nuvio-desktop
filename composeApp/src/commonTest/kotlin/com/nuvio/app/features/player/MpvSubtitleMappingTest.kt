package com.nuvio.app.features.player

import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MpvSubtitleMappingTest {
    @Test
    fun preservesForcedFlagsAndTheNativeLabelPolicy() {
        val track = mpvSubtitleTrack(3, "6", "EN", "en", true, "ass", forced = true, hideRedundantLanguage = true)
        assertEquals("", track.label)
        assertEquals(SubtitleFormatBadge.ASS, track.formatBadge)
        assertTrue(track.isForced)
        assertTrue(mpvSubtitleTrack(0, "1", "English forced", "", true, "").isForced)
        assertEquals("EN", mpvSubtitleTrack(0, "1", "EN", "en", true, "").label)
        assertNull(mpvSubtitleTrack(0, "1", "", "", false, "", hideRedundantLanguage = true).language)
    }

    @Test
    fun usesArgbAndTheRendererFontLimit() {
        assertEquals("#FFFF0000", Color.Red.toMpvColorString())
        assertEquals("#00000000", Color.Transparent.toMpvColorString())
        val style = SubtitleStyleState(fontSizeSp = 40, bottomOffset = 20)
        assertEquals(90, style.toMpvSubtitlePosition())
        assertEquals(96f, style.toMpvSubtitleFontSize(maximum = 96f))
        assertEquals(120f, style.toMpvSubtitleFontSize(maximum = 120f))
    }
}
