package com.nuvio.app.features.player.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class NativePlaybackReaderTest {
    @Test
    fun `one sample drives both playback state and polling while buffering paused or ended`() {
        val state = doubleArrayOf(50000.0, 8000.0, 18000.0, 1.5, 0.0, 0.0, 0.0, 1.0)
        var reads = 0
        val reader = NativePlaybackReader(
            readState = { handle, target -> reads++; state.copyInto(target); handle > 0 },
            readProperty = { _, _ -> "720" },
        )
        val playing = reader.read(1)
        assertEquals(1, reads)
        assertTrue(playing.isActive)
        assertTrue(playing.snapshot.isPlaying)
        assertEquals(50000L, playing.snapshot.durationMs)
        assertEquals(8000L, playing.snapshot.positionMs)
        assertEquals(18000L, playing.snapshot.bufferedPositionMs)
        assertEquals(1.5f, playing.snapshot.playbackSpeed)
        state[6] = 1.0
        val buffering = reader.read(1)
        assertTrue(buffering.isActive)
        assertFalse(buffering.snapshot.isPlaying)
        assertTrue(buffering.snapshot.isLoading)
        state[4] = 1.0
        assertFalse(reader.read(1).isActive)
        state[4] = 0.0
        state[5] = 1.0
        assertFalse(reader.read(1).isActive)
        assertSame(NativePlaybackSample.Unavailable, reader.read(0))
    }

    @Test
    fun `retries missing dimensions and refreshes on a new video configuration or handle`() {
        var revision = 1.0
        var width = 0
        var reads = 0
        val reader = NativePlaybackReader(
            readState = { _, target -> target[7] = revision; true },
            readProperty = { _, key -> reads++; if (key.endsWith("/dw")) width.toString() else "720" },
        )
        assertEquals(0, reader.read(1).snapshot.videoWidth)
        width = 1280
        assertEquals(1280, reader.read(1).snapshot.videoWidth)
        val afterFirstFrame = reads
        repeat(10) { reader.read(1) }
        assertEquals(afterFirstFrame, reads)
        revision++
        width = 1920
        assertEquals(1920, reader.read(1).snapshot.videoWidth)
        width = 640
        assertEquals(640, reader.read(2).snapshot.videoWidth)
    }
}
