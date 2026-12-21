package com.nuvio.app.features.audiosync.asr

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class InstallSpeechModelTest {
    @Test
    fun prefersOptimizedModelAndReportsBothFailures() {
        assertNull(installSpeechModel({ null }, { error("Unexpected fallback") }))
        assertNull(installSpeechModel(null, { null }))
        assertNull(installSpeechModel({ "broken" }, { null }))
        assertEquals("first; last", installSpeechModel({ "first" }, { "last" }))
    }

    @Test
    fun countsExistingFilesAndStopsOnFailure() {
        val fractions = mutableListOf<Float>()
        val failure = downloadMissingAssets(listOf(2L, 3L, 5L), { it }, { it == 2L }, fractions::add) { size, report ->
            assertEquals(3L, size)
            report(1L)
            "incomplete"
        }
        assertEquals(listOf(0.3f), fractions)
        assertEquals("incomplete", failure)
    }
}
