package com.nuvio.app.features.trailer

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrailerFormatsTest {
    @Test
    fun extractsHeightAndKeepsRolesSeparate() {
        val video = TrailerTrack("v", "video/mp4", quality = "1080p60")
        val audio = TrailerTrack("a", "audio/webm", defaultAudio = false)
        assertEquals(1080, video.candidate("client", 1, true)?.height)
        assertNull(audio.candidate("client", 1, false))
        assertEquals(false, audio.candidate("client", 1, true)?.isDefaultAudioTrack)
    }

    @Test
    fun variantWidthBreaksHeightAndBandwidthTies() {
        val first = ManifestBestVariant("a", 1920, 1080, 1_000)
        assertTrue(first.betterThan(first.copy(width = 1440)))
        assertTrue(first.betterThan(first.copy(height = 720, bandwidth = 5_000)))
    }
}
