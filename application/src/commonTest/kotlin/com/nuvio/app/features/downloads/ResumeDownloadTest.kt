package com.nuvio.app.features.downloads

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ResumeDownloadTest {
    @Test
    fun closesTheRejectedRangeBeforeOneFullRequest() = runTest {
        val calls = mutableListOf<String>()
        val response = resumeDownload(
            offset = 12L,
            request = { calls += "request $it"; 416 },
            mustRestart = { it == 416 },
            discard = { calls += "close" },
        )
        assertEquals(listOf("request 12", "close", "request 0"), calls)
        assertEquals(0L to 416, response)
    }

    @Test
    fun keepsAValidPartialResponse() = runTest {
        val response = resumeDownload(12L, { 206 }, { it == 416 }, { error("Unexpected discard") })
        assertEquals(12L to 206, response)
    }

    @Test
    fun retriesUntilSuccessAndDoesNotSwallowCancellation() = runTest {
        var attempts = 0
        val result = retryInterruptedDownload({ 0L }, transient = { it is IllegalStateException }) {
            attempts++
            if (attempts < 3) error("lost connection")
            "complete"
        }
        assertEquals("complete", result)
        assertEquals(3, attempts)
        assertFailsWith<CancellationException> {
            retryInterruptedDownload<Unit>({ 0L }, transient = { true }) {
                attempts++
                throw CancellationException()
            }
        }
        assertEquals(4, attempts)
    }
}
