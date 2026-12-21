package com.nuvio.app.features.autosync

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EmbeddedSubtitleCodecTest {
    @Test
    fun legacyMatroskaAssCodecIdsAreTreatedAsAss() {
        listOf("S_TEXT/ASS", "S_TEXT/SSA", "S_ASS", "S_SSA", "s_ass").forEach { codecId ->
            assertTrue(EmbeddedSubtitleTimelineLoader.isMatroskaAssCodec(codecId), codecId)
        }
        assertFalse(EmbeddedSubtitleTimelineLoader.isMatroskaAssCodec("S_TEXT/UTF8"))
        assertFalse(EmbeddedSubtitleTimelineLoader.isMatroskaAssCodec(null))
    }
}
