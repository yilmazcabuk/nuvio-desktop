package com.nuvio.app.features.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PrepareHlsPlaylistTest {
    @Test
    fun unfinishedPlaylistsAndInconclusiveProbesAvoidExtraReads() {
        val live = "#EXTM3U\n#EXTINF:2,\na.ts\n#EXTINF:2,\nb.ts\n"
        val requests = mutableListOf<String>()
        assertNull(prepareHlsPlaylist(live) { error("Live streams should not be probed") })
        assertNull(prepareHlsPlaylist(live + "#EXT-X-ENDLIST") {
            requests.add(it)
            ByteArray(128)
        })
        assertEquals(listOf("b.ts"), requests)
    }
}
