package com.nuvio.app.features.trailer

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class ResolveTrailerFormatsTest {
    @Test
    fun failedClientsAndManifestsDoNotDiscardTheBestMasterPlaylist() = runTest {
        val source = resolveTrailerFormats(
            clients = listOf("broken", "no-manifest", "small", "best"),
            singleUrl = true, preferredClient = "small",
            load = {
                if (it == "broken") error("failed")
                TrailerFormats(it, 1, emptyList(), emptyList(), it)
            },
            variant = {
                if (it == "no-manifest") error("failed")
                ManifestBestVariant("video-only", 1920, 1080, if (it == "best") 2_000 else 1_000)
            },
            supportsVideo = { true }, supportsAudio = { true },
            build = { error("single URL uses the master playlist") },
        )
        assertEquals("best", source?.videoUrl)
    }
}
