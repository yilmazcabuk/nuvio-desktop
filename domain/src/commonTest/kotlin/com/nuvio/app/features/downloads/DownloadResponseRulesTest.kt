package com.nuvio.app.features.downloads

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DownloadResponseRulesTest {
    @Test
    fun resumeRejectsTheWrongOffsetAndRestartsOnRangeRejection() {
        val range = DownloadRange(10, 99, 100)
        assertTrue(shouldRestartRangedDownload(416, 10, null))
        assertTrue(shouldRestartRangedDownload(206, 20, range))
        assertNull(resumeValidatedDownload(206, 20, range, 90))
        assertEquals(DownloadResume(10, 100), resumeValidatedDownload(206, 10, range, 90))
        assertEquals(DownloadResume(0, 0), resumeValidatedDownload(200, 10, null, 0))
        assertNull(range.fullResponseEndExclusive())
        assertEquals(100L, range.copy(start = 0).fullResponseEndExclusive())
    }

    @Test
    fun scheduledFailuresRespectBudgetAndDoNotRetryPermanentResponses() {
        assertTrue(shouldRetryScheduledDownload(3, 429, true))
        assertFalse(shouldRetryScheduledDownload(4, 500, true))
        assertFalse(shouldRetryScheduledDownload(1, 404, true))
        assertTrue(shouldRetryScheduledDownload(1, null, true))
        assertEquals("date", downloadValidator("W/weak", "date"))
    }

    @Test
    fun progressIncludesFirstTimedLargeAndFinalUpdates() {
        val progress = DownloadProgressWindow()
        assertTrue(progress.shouldReport(1, null, 0.0))
        assertFalse(progress.shouldReport(2, null, 0.2))
        assertTrue(progress.shouldReport(3, null, 0.5))
        assertTrue(progress.shouldReport(600_000, null, 0.6))
        assertTrue(progress.shouldReport(600_001, 600_001, 0.61))
    }
}
