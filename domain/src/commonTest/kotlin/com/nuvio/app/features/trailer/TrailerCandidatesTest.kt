package com.nuvio.app.features.trailer

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TrailerCandidatesTest {
    @Test
    fun progressiveWinsEqualResolution() {
        assertFalse(preferTrailerManifest(720, 720))
        assertTrue(preferTrailerManifest(1080, 720))
        assertFalse(preferTrailerManifest(null, null))
    }

    @Test
    fun alternativeHostsKeepTheirServerIndex() {
        val host = "rr1---sn-a-b.googlevideo.com"
        val url = "https://$host/watch"
        val candidates = trailerProbeUrls(url, host, trailerServers("sn-a-b, , sn-c-d"))
        assertEquals(listOf(url, "https://rr2---sn-c-d.googlevideo.com/watch"), candidates)
    }
}
