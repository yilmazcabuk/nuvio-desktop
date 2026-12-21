package com.nuvio.app.features.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlaybackUserAgentPolicyTest {
    @Test
    fun hostCacheIsBoundedAndExcludesLocalAddresses() {
        val policy = object : PlaybackUserAgentPolicy(mutableSetOf()) {
            override fun hostOf(url: String) = url.lowercase()
        }
        for (host in listOf("LOCALHOST", "::1", "[::1]", "127.0.0.1")) {
            policy.rememberFallbackUserAgentHost(host)
            assertFalse(policy.isFallbackUserAgentHost(host))
        }
        repeat(65) { policy.rememberFallbackUserAgentHost("host$it") }
        assertFalse(policy.isFallbackUserAgentHost("host0"))
        assertTrue(policy.isFallbackUserAgentHost("HOST64"))
    }

    @Test
    fun replacingTheAgentPreservesUnrelatedHeadersAndDesktopWhitespaceHandling() {
        val policy = object : PlaybackUserAgentPolicy(mutableSetOf(), trimHeaderNames = true) {
            override fun hostOf(url: String) = url
        }
        assertEquals(
            mapOf("User-Agent" to "NuvioPlayer/1.0", "Referer" to "ref"),
            policy.withFallbackUserAgent(mapOf(" user-agent " to "Mozilla/5.0", "Referer" to "ref")),
        )
    }
}
