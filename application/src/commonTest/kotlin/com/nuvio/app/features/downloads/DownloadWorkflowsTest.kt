package com.nuvio.app.features.downloads

import com.nuvio.app.features.p2p.P2pDownloadStream
import com.nuvio.app.features.streams.StreamSubtitle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class DownloadWorkflowsTest {
    private data class Item(override val id: String, override val videoId: String = id) : DownloadEntry {
        override val title = "title"
        override val parentMetaId = "show"
        override val seasonNumber = 1
        override val episodeNumber = 2
        override val episodeTitle = "episode"
        override val status = DownloadStatus.Completed
        override val downloadedBytes = 1L
        override val totalBytes = 1L
        override val localFileUri = "file"
        override val updatedAtEpochMs = 1L
    }

    @Test
    fun restoresOnlyActiveTransfersAfterPublishingAndPersistingChanges() {
        val events = mutableListOf<String>()
        val transfers = TransferDownloads(
            start = { id, _ -> events += "begin " + id; DownloadsTaskHandle {} },
            read = { DownloadTransfer(DownloadStatus.Downloading, 0L, null, null, null, 1L) },
            update = { _, _ -> }, now = { 1L }, defaultError = { "failed" },
        )
        val stored = listOf<DownloadEntry>(Item("complete"), Item("active"))
        val queue = ManageDownloadQueue(
            transfers, items = { stored },
            restore = { entry ->
                if (entry.id == "active") object : DownloadEntry by entry {
                    override val status = DownloadStatus.Downloading
                } else entry
            },
            removeFiles = {}, publish = {}, persist = { events += "persist" },
        )
        queue.restoreQueue(stored, { it }) { events += "initialize" }
        assertEquals(listOf("initialize", "persist", "begin active"), events)
        transfers.cancelAll()
    }

    @Test
    fun backgroundExpirationResumesOnlyTorrentsItPaused() {
        val active = listOf(Item("direct"), Item("torrent")).map { entry ->
            object : DownloadEntry by entry {
                override val status = DownloadStatus.Downloading
            }
        }
        val events = mutableListOf<String>()
        val background = BackgroundDownloads(
            items = { active }, torrent = { it.id == "torrent" },
            pause = { events += "pause " + it }, resume = { events += "resume " + it },
        )
        assertEquals(true, background.enterBackground())
        assertEquals(listOf("pause direct"), events)
        background.expire()
        background.enterForeground()
        background.enterForeground()
        assertEquals(listOf("pause direct", "pause torrent", "resume torrent"), events)
    }

    @Test
    fun replacementIsPublishedAndPersistedBeforeStarting() {
        val calls = mutableListOf<String>()
        val old = Item("old")
        val result = enqueueDownload(
            listOf(old), old.logicalContentKey,
            cancel = { calls += "cancel " + it },
            removeFiles = { calls += "delete " + it.id },
            create = { Item("new") },
            publish = { calls += "publish " + it.single().id },
            persist = { calls += "persist" },
            begin = { calls += "begin " + it },
        )
        assertEquals(DownloadEnqueueResult.Replaced, result)
        assertEquals(listOf("cancel old", "delete old", "publish new", "persist", "begin new"), calls)
    }

    @Test
    fun exactIdWinsAndUnavailableFilesAllowEpisodeFallback() {
        val items = listOf(Item("a"), Item("b"))
        assertEquals("b", items.playableDownload(" b ", "show", 1, 2) { true }?.id)
        assertEquals("a", items.playableDownload("b", " show ", 1, 2) { it.id != "b" }?.id)
    }

    @Test
    fun torrentRetriesOnlyAfterProgressAndClosesEveryAttempt() = runTest {
        val closed = mutableListOf<String>()
        var offset = 0L
        assertFailsWith<IllegalStateException> {
            transferTorrent<Unit>(
                "id", DownloadTorrentSource("a".repeat(40)), partialBytes = { offset },
                open = { P2pDownloadStream(offset.toString(), "http://local") },
                stats = { null }, close = { closed += it },
                transfer = { offset = 1L; error("failed") },
            )
        }
        assertEquals(listOf("0", "1"), closed)
    }

    @Test
    fun cancelledTorrentDoesNotRetryAfterProgress() = runTest {
        var offset = 0L
        var closed = 0
        assertFailsWith<CancellationException> {
            transferTorrent<Unit>(
                "id", DownloadTorrentSource("b".repeat(40)), partialBytes = { offset },
                open = { P2pDownloadStream("stream", "http://local") },
                stats = { null }, close = { closed++ },
                transfer = { offset++; throw CancellationException() },
            )
        }
        assertEquals(1, closed)
    }

    @Test
    fun offlineSubtitlesResumeMissingTracksAndCheckpointOnlyValidResponses() = runTest {
        val saved = DownloadedSubtitle("https://one", "3.srt", "en")
        val duplicate = StreamSubtitle("https://two", "it")
        val requests = mutableListOf<String>()
        val checkpoints = mutableListOf<Pair<List<DownloadedSubtitle>, Boolean>>()
        downloadOfflineSubtitles(
            sourceSubtitles = listOf(StreamSubtitle("https://one", "en"), duplicate, StreamSubtitle("file:x", "fr")),
            tracks = listOf(saved, DownloadedSubtitle("https://two", "4.srt", "it")),
            complete = true, exists = { it == "3.srt" },
            loadAddons = { listOf(duplicate, StreamSubtitle("https://bad", "ar")) },
            fetch = { requests += it.url; it.url },
            isValid = { body, _ -> body.endsWith("two") }, fileExtension = { _, _ -> "vtt" },
            save = { _, _ -> }, saveManifest = { tracks, complete -> checkpoints += tracks to complete },
        )
        assertEquals(listOf("https://two", "https://bad"), requests)
        val expected = listOf(saved, DownloadedSubtitle("https://two", "4.vtt", "it"))
        assertEquals(listOf(expected to false, expected to true), checkpoints)
    }
}
