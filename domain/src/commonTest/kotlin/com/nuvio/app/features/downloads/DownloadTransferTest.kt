package com.nuvio.app.features.downloads

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DownloadTransferTest {
    @Test
    fun onlyDirectFileUrlsAreEligible() {
        assertTrue("https://host/video.mkv?token=abc".isSupportedDownloadUrl())
        for (suffix in listOf(".M3U8?auth=abc", ".torrent", ".mpd")) {
            assertFalse("https://host/file$suffix".isSupportedDownloadUrl())
        }
        assertFalse("magnet:?xt=abc".isSupportedDownloadUrl())
    }

    @Test
    fun fileNamesAndReplacementKeysDistinguishEpisodes() {
        assertEquals("tt1|movie", downloadContentKey(" tt1 ", null, null))
        assertEquals("tt1|2|3", downloadContentKey(" tt1 ", 2, 3))
        assertEquals(
            "Show S02E03 One_Two_id.mkv",
            downloadFileName("Show", 2, 3, "One/Two", "", "https://host/path", "x.MKV", "id"),
        )
    }
}
