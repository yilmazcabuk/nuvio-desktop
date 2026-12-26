package com.nuvio.app.features.player.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class NativeTrackCacheTest {
    @Test
    fun `retains unchanged lists and applies late selections and removals`() {
        var revision = 1L
        val cache = NativeTrackCache { _, known ->
            if (known == revision) null else when (revision) {
                1L -> """{"revision":1,"audioTracks":[{"id":"5","selected":false}]}"""
                2L -> """{"revision":2,"audioTracks":[{"id":"5","selected":true}],"subtitleTracks":[
                    {"index":0,"id":"1","external":true},{"index":1,"id":"3","language":"en","forced":true}]}"""
                else -> """{"revision":3,"audioTracks":[],"subtitleTracks":[]}"""
            }
        }
        val first = cache.read(10)
        assertFalse(first.audio.single().isSelected)
        assertSame(first.audio, cache.read(10).audio)
        revision++
        val second = cache.read(10)
        assertTrue(second.audio.single().isSelected)
        assertEquals(2, second.subtitleTracks.size)
        assertEquals(1, second.builtInSubtitles.single().index)
        assertTrue(second.builtInSubtitles.single().isForced)
        assertSame(second.builtInSubtitles, cache.read(10).builtInSubtitles)
        revision++
        assertTrue(cache.read(10).audio.isEmpty())
        assertTrue(cache.read(10).builtInSubtitles.isEmpty())
    }

    @Test
    fun `scopes revisions to the current player and retries failed reads`() {
        var fail = false
        val cache = NativeTrackCache { handle, known ->
            if (fail) error("player unavailable")
            if (known == 1L) null else """{"revision":1,"audioTracks":[{"id":"$handle"}]}"""
        }
        assertEquals("10", cache.read(10).audio.single().id)
        fail = true
        assertTrue(cache.read(11).audio.isEmpty())
        fail = false
        assertEquals("11", cache.read(11).audio.single().id)
        assertTrue(cache.read(0).audio.isEmpty())
    }
}
