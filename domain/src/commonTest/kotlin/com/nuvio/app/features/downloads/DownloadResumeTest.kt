package com.nuvio.app.features.downloads

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DownloadResumeTest {
    @Test
    fun validatesReturnedBoundsAndUnit() {
        assertEquals(DownloadRange(4, 9, null), parseDownloadRange(" Bytes 4-9/* "))
        assertNull(parseDownloadRange("Bytes 4-9/10", strictUnit = true))
        for (value in listOf("bytes 9-4/10", "bytes 0-10/10", "bytes 0-1/99999999999999999999", "bytes */4")) {
            assertNull(parseDownloadRange(value))
        }
    }

    @Test
    fun usesOffsetOnlyForPartialResponses() {
        assertEquals(DownloadResume(4, 10), resolveDownloadResume(4, 206, "bytes 4-6/10", 3))
        assertEquals(DownloadResume(4, 7), resolveDownloadResume(4, 206, "bytes 4-6/*", 3))
        assertEquals(DownloadResume(0, 3), resolveDownloadResume(4, 200, null, 3))
        assertNull(resolveDownloadResume(4, 200, null, 0).total)
    }

    @Test
    fun progressRenewsTheBudget() {
        val budget = DownloadRetryBudget()
        assertEquals(listOf<Long?>(2000L, 4000L, 8000L, 16000L, 30000L), List(5) { budget.nextDelayMs(false) })
        repeat(5) { assertEquals(30000L, budget.nextDelayMs(false)) }
        assertNull(budget.nextDelayMs(false))
        assertEquals(2000L, budget.nextDelayMs(true))
        assertTrue(listOf(408, 429, 503).all(::isTransientDownloadStatus))
    }
}
