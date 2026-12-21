package com.nuvio.app.features.downloads

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DownloadLiveStatusTest {
    private data class Item(
        override val id: String,
        override val status: DownloadStatus,
        override val updatedAtEpochMs: Long,
        override val totalBytes: Long? = 3L,
    ) : DownloadEntry {
        override val title = id
        override val videoId = id
        override val parentMetaId = id
        override val seasonNumber: Int? = null
        override val episodeNumber: Int? = null
        override val episodeTitle: String? = null
        override val downloadedBytes = 2L
        override val localFileUri: String? = null
    }

    @Test
    fun latestActiveItemWinsAndProgressIsBounded() {
        val active = Item("a", DownloadStatus.Downloading, 10)
        val other = Item("b", DownloadStatus.Paused, 20)
        assertEquals(active, listOf(other, active.copy(updatedAtEpochMs = 5), active).primaryDownload())
        assertNull(listOf(other.copy(status = DownloadStatus.Completed)).primaryDownload())
        assertEquals(66, downloadProgressPercent(active))
        assertEquals(-1, downloadProgressPercent(active.copy(totalBytes = null)))
        assertEquals(100, downloadProgressPercent(active.copy(totalBytes = 1)))
    }
}
