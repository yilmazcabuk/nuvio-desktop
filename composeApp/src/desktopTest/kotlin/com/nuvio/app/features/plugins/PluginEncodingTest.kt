package com.nuvio.app.features.plugins

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PluginEncodingTest {
    @Test
    fun handlesUnpaddedDataAndUnicode() {
        val value = "Nuvio 🚀"
        assertEquals(value, pluginBase64Decode(pluginBase64Encode(value).trimEnd('=')))
        assertEquals(value, pluginHexToUtf8(pluginUtf8ToHex(value)))
        assertEquals("???", pluginBase64Decode("Pz8_"))
    }

    @Test
    fun preservesHexInputConventions() {
        assertContentEquals(byteArrayOf(1, 35), pluginHexToByteArray("0x1 23"))
        assertFailsWith<NumberFormatException> { pluginHexToByteArray("zz") }
    }
}
