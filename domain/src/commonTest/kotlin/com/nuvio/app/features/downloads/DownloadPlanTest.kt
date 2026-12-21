package com.nuvio.app.features.downloads

import com.nuvio.app.features.streams.StreamBehaviorHints
import com.nuvio.app.features.streams.StreamItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class DownloadPlanTest {
    private val stream = StreamItem(addonName = "a", addonId = "id", infoHash = "a".repeat(40))

    @Test
    fun prefersDirectUrlAndRejectsEncryptedOrSegmentedFilesWithoutLoadingTorrentPreferences() {
        val direct = stream.copy(url = " https://example.test/a.mp4 ")
        val source = direct.planDownload(false) { error("loaded P2P preferences") }
        assertEquals(DownloadPlan.Source("https://example.test/a.mp4", null), source)
        for (item in listOf(
            direct.copy(behaviorHints = StreamBehaviorHints(clearKeys = "key")),
            direct.copy(url = "https://example.test/a.m3u8?x"),
        )) {
            assertEquals(DownloadPlan.Rejected(DownloadEnqueueResult.UnsupportedFormat), item.planDownload(true) { true })
        }
    }

    @Test
    fun torrentRequiresBothVisibilityAndOptIn() {
        assertEquals(DownloadPlan.Rejected(DownloadEnqueueResult.UnsupportedFormat), stream.planDownload(false) { true })
        assertEquals(DownloadPlan.Rejected(DownloadEnqueueResult.P2pDisabled), stream.planDownload(true) { false })
        val source = assertIs<DownloadPlan.Source>(stream.planDownload(true) { true })
        assertTrue(source.url.startsWith("magnet:"))
        assertEquals(stream.infoHash, source.torrent?.infoHash)
    }

    @Test
    fun downloaderOwnsRangeAndEncoding() {
        val headers = mapOf(" Range " to "a", "accept-encoding" to "b", "Key " to " value ", " " to "bad")
        assertEquals(mapOf("Key" to "value"), sanitizeDownloadRequestHeaders(headers))
        assertEquals("a", sanitizeDownloadResponseHeaders(headers)["Range"])
    }
}
