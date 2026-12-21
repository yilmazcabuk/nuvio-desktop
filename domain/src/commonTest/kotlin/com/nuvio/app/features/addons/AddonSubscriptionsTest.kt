package com.nuvio.app.features.addons

import kotlin.test.Test
import kotlin.test.assertEquals

class AddonSubscriptionsTest {
    @Test
    fun normalizesSchemeAndPathWhilePreservingQuery() {
        val expected = "https://example.test/an%20addon/manifest.json?x=1"
        assertEquals(expected, normalizeAddonManifestUrl(" stremio://example.test/an addon/?x=1#fragment "))
        assertEquals(listOf(expected), dedupeManifestUrls(listOf(expected, "https://example.test/an addon?x=1")))
    }
}
