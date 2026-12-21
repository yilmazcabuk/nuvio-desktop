package com.nuvio.app.features.audiosync.asr

import com.nuvio.app.features.audiosync.AudioSyncLock
import com.nuvio.app.features.audiosync.SpeechTimeline
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AsrAlignmentTest {
    private val lock = object : AudioSyncLock {
        override fun <T> withLock(action: () -> T) = action()
    }

    private val alignment = AsrAlignment(SpeechTimeline(lock))
    private fun mapping(shift: Double, final: Boolean = true) = AsrLock(1.0, shift, "a", 1.0, false, final)

    @Test
    fun ignoresJitterAndRequiresRepeatedEvidenceBeforeMovingAFinalMapping() {
        assertTrue(alignment.accept(mapping(0.0)))
        assertTrue(alignment.locked)
        assertFalse(alignment.accept(mapping(299.0)))
        assertFalse(alignment.accept(mapping(1200.0)))
        assertFalse(alignment.accept(mapping(0.0)))
        assertFalse(alignment.accept(mapping(1200.0)))
        assertTrue(alignment.accept(mapping(1300.0)))
    }

    @Test
    fun resetDropsPendingEvidenceAndProvisionalUpdatesAllowSmallerChanges() {
        assertTrue(alignment.accept(mapping(0.0, false)))
        assertFalse(alignment.locked)
        assertFalse(alignment.accept(mapping(149.0, false)))
        assertTrue(alignment.accept(mapping(151.0, false)))
        assertTrue(alignment.accept(mapping(151.0)))
        alignment.reset()
        assertFalse(alignment.locked)
        assertTrue(alignment.accept(mapping(1200.0)))
    }
}
