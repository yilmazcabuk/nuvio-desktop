package com.nuvio.app.features.streams

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StreamModelsTest {

    private val hexHash = "0123456789abcdef0123456789abcdef01234567"
    // -----------------------------------------------------------------------
    // Parser integration — torrent:// in JSON url field
    // -----------------------------------------------------------------------

    @Test
    fun `parser preserves torrent scheme url and stream is correctly classified`() {
        val streams = StreamParser.parse(
            payload = """
                {
                  "streams": [
                    {
                      "url": "torrent://$hexHash",
                      "name": "1080p"
                    }
                  ]
                }
            """.trimIndent(),
            addonName = "Addon",
            addonId = "addon.id",
        )

        val stream = streams.single()
        assertTrue(stream.isTorrentStream)
        assertNull(stream.playableDirectUrl)
        assertEquals(hexHash, stream.p2pInfoHash)
    }

    @Test
    fun `parser keeps normal http stream playable and not torrent`() {
        val streams = StreamParser.parse(
            payload = """
                {
                  "streams": [
                    {
                      "url": "https://cdn.example.com/video.mp4",
                      "name": "1080p"
                    }
                  ]
                }
            """.trimIndent(),
            addonName = "Addon",
            addonId = "addon.id",
        )

        val stream = streams.single()
        assertFalse(stream.isTorrentStream)
        assertEquals("https://cdn.example.com/video.mp4", stream.playableDirectUrl)
        assertNull(stream.p2pInfoHash)
    }

    @Test
    fun `parser keeps externalUrl as external target instead of playable URL`() {
        val streams = StreamParser.parse(
            payload = """
                {
                  "streams": [
                    {
                      "externalUrl": "https://megogo.net/ua/search-extended?query=Barbie",
                      "name": "Watch on Megogo"
                    }
                  ]
                }
            """.trimIndent(),
            addonName = "Ukrainian Streams",
            addonId = "addon.ukrainian.streams",
        )

        val stream = streams.single()
        assertNull(stream.playableDirectUrl)
        assertEquals("https://megogo.net/ua/search-extended?query=Barbie", stream.externalOpenUrl)
        assertTrue(stream.shouldOpenExternally)
        assertTrue(stream.isSelectableForPlayback(debridEnabled = false))
    }

}
