package com.nuvio.app.features.trailer

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SelectTrailerPlaybackTest {
    private fun stream(url: String) =
        StreamCandidate("client", 1, url, 1.0, 0, "mime", false, 720, 30, "mp4")

    private val options = TrailerCandidates(
        ManifestCandidate("client", 1, "master", "variant", 1080, 0),
        stream("combined"), stream("video"), stream("audio"),
    )

    @Test
    fun fallbackKeepsTheExpectedManifestAndAudioPolicy() = runTest {
        val noVideo = options.copy(video = null)
        assertEquals(TrailerPlaybackSource("variant"), noVideo.selectWithOptionalAudio { it })
        assertEquals(TrailerPlaybackSource("master", "audio"), noVideo.selectPreferredStreams { it })
        assertNull(options.selectWithOptionalAudio { null })
    }

    @Test
    fun higherManifestWinsUnlessThePlayerPrefersSeparateTracks() = runTest {
        val master = options.selectPairedStreams(false, { it })
        assertEquals(TrailerPlaybackSource("master"), master?.source)
        val paired = options.selectPairedStreams(true, { it })
        assertEquals(TrailerPlaybackSource("video", "audio"), paired?.source)
    }

    @Test
    fun blockedAudioFallsBackToCombinedBeforeVideoOnly() = runTest {
        var blocked = false
        val selection = options.selectPairedStreams(
            alwaysPreferSeparate = true,
            probe = { it.takeUnless { url -> url == "audio" } },
            onAudioBlocked = { blocked = true },
        )
        assertTrue(blocked)
        assertEquals(TrailerPlaybackSource("master"), selection?.source)
        val picture = options.selectPairedStreams(true, { it.takeIf { url -> url == "video" } })
        assertEquals(TrailerPlaybackSource("video"), picture?.source)
    }
}
