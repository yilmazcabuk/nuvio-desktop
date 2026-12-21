package com.nuvio.app.features.downloads

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** An obsolete scheduler generation must not start a transfer, publish a failure or request retries. */
suspend fun <F> runScheduledDownload(
    active: () -> Boolean,
    prepare: suspend () -> Unit,
    existing: () -> F?,
    torrent: DownloadTorrentSource?,
    fetchTorrent: suspend (DownloadTorrentSource) -> F,
    fetchDirect: suspend () -> F,
    complete: (F) -> Unit,
    retryable: (Exception) -> Boolean,
    retry: () -> Unit,
    fail: (Exception) -> Unit,
): Boolean {
    if (!active()) return false
    try {
        prepare()
        currentCoroutineContext().ensureActive()
        if (!active()) return false
        val file = existing() ?: if (torrent == null) fetchDirect() else fetchTorrent(torrent)
        currentCoroutineContext().ensureActive()
        if (active()) complete(file)
        return false
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        currentCoroutineContext().ensureActive()
        if (!active()) return false
        if (!retryable(error)) {
            fail(error)
            return false
        }
        retry()
        return true
    }
}

/** Pause direct transfers immediately and allow torrent transfers a limited background interval. */
class BackgroundDownloads<T : DownloadEntry>(
    private val items: () -> List<T>,
    private val torrent: (T) -> Boolean,
    private val pause: (String) -> Unit,
    private val resume: (String) -> Unit,
) {
    private val expired = mutableSetOf<String>()

    fun enterBackground(): Boolean {
        val active = items().filter { it.isDownloading() }
        active.filterNot(torrent).forEach { pause(it.id) }
        return active.any(torrent)
    }

    fun expire() {
        items().filter { it.isDownloading() && torrent(it) }.forEach {
            expired += it.id
            pause(it.id)
        }
    }

    fun enterForeground() {
        val ids = expired.toList()
        expired.clear()
        ids.forEach(resume)
    }
}
