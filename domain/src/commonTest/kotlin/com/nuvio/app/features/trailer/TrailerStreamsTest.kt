package com.nuvio.app.features.trailer

import kotlin.test.Test
import kotlin.test.assertEquals

class TrailerStreamsTest {
    @Test
    fun originalAudioAndCompatibleContainersLeadEquivalentTracks() {
        val original = StreamCandidate("a", 1, "url", 10.0, 100, "audio/mp4", false, 0, 0, "m4a")
        val alternative = original.copy(isDefaultAudioTrack = false, score = 20.0)
        val webm = original.copy(client = "b", ext = "webm")
        val tracks = listOf(alternative, webm, original)
        assertEquals(listOf(original, webm, alternative), sortCandidates(tracks))
        assertEquals(webm, pickBestForClient(tracks, "b"))
        assertEquals(original, pickBestForClient(tracks, "unknown"))
    }
}
