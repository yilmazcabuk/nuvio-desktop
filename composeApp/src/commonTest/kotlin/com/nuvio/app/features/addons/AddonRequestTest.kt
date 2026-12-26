package com.nuvio.app.features.addons

import kotlin.test.Test
import kotlin.test.assertEquals

class AddonRequestTest {
    @Test
    fun emptyPostAndGetHaveDistinctHeaders() {
        assertEquals(mapOf("Accept" to "application/json"), addonJsonHeaders(null))
        assertEquals("application/json", addonJsonHeaders("")["Content-Type"])
    }
}
