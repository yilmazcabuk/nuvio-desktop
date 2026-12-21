package com.nuvio.app.features.streams

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StreamLinkReuseTest {
    @Test
    fun neverSaveSessionUrlsAsOrdinaryLinks() {
        assertEquals(StreamLinkReuse.RELEASE, streamLinkReuse(engineUrl = true, serverStream = false))
        assertEquals(StreamLinkReuse.NONE, streamLinkReuse(engineUrl = false, serverStream = true))
        assertEquals(StreamLinkReuse.DIRECT, streamLinkReuse(engineUrl = false, serverStream = false))
    }

    @Test
    fun expiryIncludesExactBoundaryAndAcceptsReleasesAndTorrentsWithoutUrls() {
        assertTrue(isReusableStreamLink(100, 90, 10, "", null, "release"))
        assertTrue(isReusableStreamLink(100, 90, 10, "", "hash", null))
        assertFalse(isReusableStreamLink(101, 90, 10, "url", null, null))
        assertFalse(isReusableStreamLink(100, 90, 10, " ", null, ""))
        assertFalse(isReusableStreamLink(100, 0, 100, "url", null, null))
    }
}
