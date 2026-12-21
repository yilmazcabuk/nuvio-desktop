package com.nuvio.app.features.addons

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AddonRequestTest {
    @Test
    fun emptyPostAndGetHaveDistinctHeaders() {
        assertEquals(mapOf("Accept" to "application/json"), addonJsonHeaders(null))
        assertEquals("application/json", addonJsonHeaders("")["Content-Type"])
    }

    @Test
    fun oldManifestLinesWithoutAnEnabledFlagRemainEnabled() {
        assertNull(parseEnabledStateLine("  "))
        assertEquals("manifest" to true, parseEnabledStateLine("manifest"))
        assertEquals("manifest" to false, parseEnabledStateLine(" manifest\tFalse "))
    }
}
