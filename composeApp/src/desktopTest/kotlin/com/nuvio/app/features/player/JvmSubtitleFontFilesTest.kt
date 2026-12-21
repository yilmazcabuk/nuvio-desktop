package com.nuvio.app.features.player

import java.io.IOException
import java.io.RandomAccessFile
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class JvmSubtitleFontFilesTest {
    @get:Rule val folder = TemporaryFolder()
    private val files = JvmSubtitleFontFiles { folder.root }
    private val fontId = "custom-01234567-89ab-cdef-0123-456789abcdef"

    @Test
    fun replacesAnExistingIndexAndLeavesTheFontIntact() {
        val font = byteArrayOf(1, 2, 3)
        files.write(fontId, font)
        files.write("fonts.json", """[{"id":"$fontId","name":"Font"}]""".encodeToByteArray())
        files.write("fonts.json", "[]".encodeToByteArray())

        assertContentEquals("[]".encodeToByteArray(), files.read("fonts.json"))
        assertContentEquals(font, files.read(fontId))
        assertEquals(setOf("fonts.json", fontId), folder.root.resolve("subtitle-fonts").list()?.toSet())
    }

    @Test
    fun failedReplacementPreservesTheTargetAndRemovesTheTemporaryFile() {
        val target = folder.newFolder("subtitle-fonts", "fonts.json")
        target.resolve("marker").writeText("original")

        assertFailsWith<IOException> { files.write("fonts.json", byteArrayOf(1)) }

        assertEquals("original", target.resolve("marker").readText())
        assertEquals(listOf("fonts.json"), target.parentFile.list()?.toList())
    }

    @Test
    fun rejectsUnknownNamesAndIgnoresMissingOrOversizeFiles() {
        for (name in listOf("../fonts.json", "custom-short", "fonts.json.tmp", "default")) {
            assertFailsWith<IllegalArgumentException> { files.read(name) }
            assertFailsWith<IllegalArgumentException> { files.write(name, byteArrayOf(1)) }
        }
        assertNull(files.read(fontId))
        val directory = folder.newFolder("subtitle-fonts")
        RandomAccessFile(directory.resolve(fontId), "rw").use { it.setLength(MaxSubtitleFontBytes + 1L) }
        assertNull(files.read(fontId))
    }
}
