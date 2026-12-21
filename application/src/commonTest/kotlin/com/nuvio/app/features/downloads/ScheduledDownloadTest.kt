package com.nuvio.app.features.downloads

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ScheduledDownloadTest {
    @Test
    fun existingFilesWinAndStaleTransfersCannotFinishOrRetry() = runTest {
        var active = true
        val events = mutableListOf<String>()
        suspend fun run(existing: String?, download: () -> String) = runScheduledDownload(
            active = { active }, prepare = {}, existing = { existing }, torrent = null,
            fetchTorrent = { error("unexpected torrent") }, fetchDirect = { download() },
            complete = { events += it }, retryable = { true }, retry = { events += "retry" },
            fail = { events += "failure" },
        )
        assertFalse(run("existing") { error("should not download") })
        assertTrue(run(null) { error("transient") })
        assertFailsWith<CancellationException> { run(null) { throw CancellationException() } }
        assertFalse(run(null) { active = false; "stale" })
        active = true
        assertFalse(run(null) { active = false; error("stale") })
        assertEquals(listOf("existing", "retry"), events)
    }
}
