package com.nuvio.app.features.debrid

import com.nuvio.app.features.streams.StreamClientResolve
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DebridDownloadTest {
    @Test
    fun explicitMagnetWinsAndDuplicateOrDhtSourcesAreOmitted() {
        val request = StreamClientResolve(infoHash = "abc", sources = listOf("tracker:one", "one", "dht:skip"))
        assertEquals("magnet:?xt=urn:btih:abc&tr=one", DebridMagnetBuilder.fromClient(request))
        assertEquals("given", DebridMagnetBuilder.fromClient(request.copy(magnetUri = "given")))
    }

    @Test
    fun rejectsBlankLinksAndResolvesMetadataInOrder() {
        val file = DebridTorrentFile(2, "video", null)
        val link = DebridDownload("url", " ", null)
        assertEquals(DirectDebridResolveResult.Success("url", "video", 3), link.toResolvedLink(file, "fallback", 3))
        assertEquals(DirectDebridResolveResult.Stale, link.copy(url = " ").toResolvedLink(file, "fallback", 3))
        assertNull(downloadedLink("downloading", listOf("link")))
        assertEquals("link", downloadedLink("DOWNLOADED", listOf(" ", "link")))
        assertEquals(DirectDebridResolveResult.NotCached, directDownloadRejection("not found", null))
    }
}
