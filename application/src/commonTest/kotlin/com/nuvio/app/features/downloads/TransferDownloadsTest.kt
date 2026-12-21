package com.nuvio.app.features.downloads

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TransferDownloadsTest {
    private val requests = mutableListOf<DownloadCallbacks>()
    private var state = DownloadTransfer(DownloadStatus.Downloading, 0L, null, null, null, 0L)
    private var cancellations = 0
    private var clock: () -> Long = { 42L }

    private fun workflow(onStart: (DownloadCallbacks) -> Unit = {}) = TransferDownloads(
        start = { _, callbacks ->
            requests += callbacks
            onStart(callbacks)
            DownloadsTaskHandle { cancellations++ }
        },
        read = { state },
        update = { _, change -> state = change(state) },
        now = { clock() },
        defaultError = { "download failed" },
    )

    @Test
    fun lateCallbacksCannotOverwriteTheResumedDownload() {
        val workflow = workflow()
        workflow.begin("a")
        workflow.begin("a")
        val first = requests.single()
        first.progress(100, 300)
        workflow.pause("a")
        assertEquals(1, cancellations)
        assertEquals(DownloadStatus.Paused, state.status)
        workflow.resume("a")
        first.success("stale", 42)
        first.failure("stale")
        assertEquals(DownloadStatus.Downloading, state.status)
        assertNull(state.localFileUri)
        assertEquals(2, requests.size)
        requests.last().success("saved", null)
        assertEquals(DownloadTransfer(DownloadStatus.Completed, 100, 300, "saved", null, 42), state)
    }

    @Test
    fun synchronousFailuresStopAfterThreeAttemptsAndPermitManualRetry() {
        val workflow = workflow { if (requests.size <= 3) it.failure("") }
        workflow.begin("b")
        assertEquals(3, requests.size)
        assertEquals(DownloadStatus.Failed, state.status)
        assertEquals("download failed", state.errorMessage)
        workflow.resume("b")
        assertEquals(4, requests.size)
        requests.last().success("saved", 14)
        assertEquals(14, state.downloadedBytes)
        assertNull(state.errorMessage)
    }

    @Test
    fun progressCannotUndoAPauseWhileReadingTheClock() {
        val workflow = workflow()
        workflow.begin("a")
        clock = {
            clock = { 43L }
            workflow.pause("a")
            42L
        }
        requests.single().progress(10, 100)
        assertEquals(DownloadStatus.Paused, state.status)
        assertEquals(43L, state.updatedAtEpochMs)
    }

    @Test
    fun cancellingAllDetachesAllCallbacks() {
        val workflow = workflow()
        workflow.begin("a")
        workflow.begin("b")
        workflow.cancelAll()
        requests.forEach { it.failure("cancelled") }
        assertEquals(2, cancellations)
        assertEquals(2, requests.size)
        assertNull(state.errorMessage)
    }
}
