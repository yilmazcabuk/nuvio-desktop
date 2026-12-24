package com.nuvio.app.features.player.desktop

import kotlin.test.Test
import kotlin.test.assertEquals

class DesktopSubtitleNormalizerTest {
    @Test
    fun repairsUtf8Cp1252MojibakeMusicNotes() {
        val input = "1\n00:00:01,000 --> 00:00:03,000\nâ™ª Singing in the rain â™«\n"
        val expected = "1\n00:00:01,000 --> 00:00:03,000\n♪ Singing in the rain ♫\n"
        assertEquals(expected, DesktopSubtitleNormalizer.normalizeSubtitleText(input))
    }

    @Test
    fun repairsStandaloneCaptionTmMarkersWithoutTouchingBrandTrademarks() {
        val input = """
            1
            00:00:01,000 --> 00:00:03,000
            ™ Soft piano music ™

            2
            00:00:04,000 --> 00:00:06,000
            <i>™ Dramatic theme ™</i>

            3
            00:00:07,000 --> 00:00:09,000
            ™

            4
            00:00:10,000 --> 00:00:12,000
            Presented in Dolby™ Atmos by Sony™
        """.trimIndent()

        val expected = """
            1
            00:00:01,000 --> 00:00:03,000
            ♪ Soft piano music ♪

            2
            00:00:04,000 --> 00:00:06,000
            <i>♪ Dramatic theme ♪</i>

            3
            00:00:07,000 --> 00:00:09,000
            ♪

            4
            00:00:10,000 --> 00:00:12,000
            Presented in Dolby™ Atmos by Sony™
        """.trimIndent()

        assertEquals(expected, DesktopSubtitleNormalizer.normalizeSubtitleText(input))
    }

    @Test
    fun detectsSubtitleFormatExtension() {
        assertEquals("ass", DesktopSubtitleNormalizer.detectExtension("https://sub.example/a?x=1", "[Script Info]\nTitle: x"))
        assertEquals("vtt", DesktopSubtitleNormalizer.detectExtension("https://sub.example/a", "WEBVTT\n\n00:00.000 --> 00:01.000\nHi"))
        assertEquals("srt", DesktopSubtitleNormalizer.detectExtension("https://sub.example/a.srt", "1\n00:00:01,000 --> 00:00:02,000\nHi"))
    }
}
