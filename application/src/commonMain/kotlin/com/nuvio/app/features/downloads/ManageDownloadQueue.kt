package com.nuvio.app.features.downloads

/** Keeps transfer operations ordered with publication and persistence of the queue. */
class ManageDownloadQueue<T : DownloadEntry>(
    private val transfers: TransferDownloads,
    private val items: () -> List<T>,
    private val restore: (T) -> T,
    private val removeFiles: (T) -> Unit,
    private val publish: (List<T>) -> Unit,
    private val persist: () -> Unit,
) {
    fun pauseActive() {
        items().filter { it.isDownloading() }.forEach { transfers.pause(it.id) }
    }

    fun resumePaused() {
        items().filter { it.status == DownloadStatus.Paused }.forEach { transfers.resume(it.id) }
    }

    fun reattach(id: String) {
        val item = items().firstOrNull { it.id == id } ?: return
        transfers.cancel(id)
        val restored = restore(item)
        publish(items().map { if (it.id == id) restored else it })
        persist()
        if (restored.isDownloading()) transfers.begin(restored.id)
    }

    fun cancel(id: String) {
        val item = items().firstOrNull { it.id == id } ?: return
        transfers.cancel(id)
        removeFiles(item)
        publish(items().filterNot { it.id == id })
        persist()
    }

    fun restoreQueue(stored: List<T>, normalizeUri: (T) -> T, initialize: (List<T>) -> Unit) {
        val normalized = stored.map { normalizeUri(restore(it)) }
        initialize(normalized)
        if (normalized != stored) persist()
        normalized.filter { it.isDownloading() }.forEach { transfers.begin(it.id) }
    }
}
