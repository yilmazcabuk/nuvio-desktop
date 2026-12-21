package com.nuvio.app.features.watchprogress

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class PlaybackProgressTest {
    @Test
    fun normalizingCompletedPlaybackRetainsTheUpstreamPosition() {
        val raw = PlaybackProgress(940_000, 1_000_000, 94f, false)
        val normalized = raw.normalizedCompletion()
        assertTrue(normalized.isCompleted)
        assertEquals(940_000L, normalized.lastPositionMs)
        assertEquals(94f, normalized.progressPercent)
        assertSame(normalized, normalized.normalizedCompletion())
    }

    @Test
    fun percentagesRecoverUnknownDurationsButHistoryDoesNotResume() {
        val remote = PlaybackProgress(-50, 0, 20f, false)
        assertEquals(40_000L, remote.resolveResumePosition(200_000))
        assertTrue(remote.isInProgress(historyOnly = false))
        assertFalse(remote.isInProgress(historyOnly = true))
        assertEquals(0L, remote.normalizedCompletion().lastPositionMs)
        assertEquals(100f, PlaybackProgress(0, 0, null, true).normalizedCompletion().progressPercent)
    }

    @Test
    fun conflictTolerancePrefersAResumeWithinOneSecondRegardlessOfInputOrder() {
        val resume = ProgressSnapshot(1_000, true)
        val completed = ProgressSnapshot(2_000, false)
        assertFalse(shouldReplaceProgressSnapshot(resume, completed))
        assertTrue(shouldReplaceProgressSnapshot(completed, resume))
        assertTrue(shouldReplaceProgressSnapshot(resume, completed.copy(lastUpdatedEpochMs = 2_001)))
        assertFalse(shouldReplaceProgressSnapshot(resume, resume))
    }
}
