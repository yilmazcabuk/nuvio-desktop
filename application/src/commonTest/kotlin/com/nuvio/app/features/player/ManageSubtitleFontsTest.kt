package com.nuvio.app.features.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith

class ManageSubtitleFontsTest {
    private val files = mutableMapOf<String, ByteArray>()
    private var index = emptyList<SubtitleFont>()
    private var renderable = true
    private val fonts = ManageSubtitleFonts(object : SubtitleFontStore {
        override fun installed() = index
        override fun saveIndex(fonts: List<SubtitleFont>) { index = fonts }
        override fun read(id: String) = files[id]
        override fun write(id: String, bytes: ByteArray) { files[id] = bytes }
        override fun canRender(id: String) = renderable
        override fun remove(id: String) { files.remove(id) }
    }) { "font-${files.size}" }
    private val bytes = byteArrayOf(0, 1, 0, 0, 0, 1) + ByteArray(22)

    @Test
    fun identicalBytesReuseTheExistingFontAndRemovalUpdatesTheIndex() {
        val first = fonts.import("First.ttf", bytes)
        assertEquals(first, fonts.import("Renamed.ttf", bytes.copyOf()))
        assertEquals(listOf(first), index)
        fonts.remove(first.id)
        assertEquals(emptyList(), index)
        assertFalse(first.id in files)
    }

    @Test
    fun aFontRejectedByThePlatformIsRolledBack() {
        renderable = false
        assertFailsWith<IllegalArgumentException> { fonts.import("Broken.ttf", bytes) }
        assertEquals(emptyList(), index)
        assertEquals(emptyMap(), files)
    }
}
