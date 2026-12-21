package com.nuvio.app.features.downloads

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate

fun interface DownloadsTaskHandle {
    fun cancel()
}

interface DownloadCallbacks {
    fun progress(received: Long, total: Long?)
    fun success(uri: String, total: Long?)
    fun failure(message: String)
    fun paused()
}

/** Each transfer attempt owns its callbacks, including when start calls back synchronously. */
class TransferDownloads(
    private val start: (String, DownloadCallbacks) -> DownloadsTaskHandle?,
    private val read: (String) -> DownloadTransfer?,
    private val update: (String, (DownloadTransfer) -> DownloadTransfer) -> Unit,
    private val now: () -> Long,
    private val defaultError: () -> String,
) {
    private val active = MutableStateFlow(emptyMap<String, Attempt>())

    fun begin(id: String) {
        if (read(id)?.status != DownloadStatus.Downloading) return
        val attempt = Attempt(id, 1)
        while (true) {
            val running = active.value
            if (id in running) return
            if (active.compareAndSet(running, running + (id to attempt))) break
        }
        attempt.launch()
    }

    fun cancel(id: String) {
        active.getAndUpdate { it - id }[id]?.cancel()
    }

    fun cancelAll() {
        active.getAndUpdate { emptyMap() }.values.forEach { it.cancel() }
    }

    fun pause(id: String) {
        cancel(id)
        val time = now()
        update(id) { if (it.status == DownloadStatus.Downloading) it.paused(time) else it }
    }

    fun resume(id: String) {
        if (read(id)?.canResume != true) return
        val time = now()
        update(id) { if (it.canResume) it.resumed(time) else it }
        begin(id)
    }

    private inner class Attempt(val id: String, val number: Int) : DownloadCallbacks {
        private val handle = MutableStateFlow<DownloadsTaskHandle?>(null)

        fun launch() {
            try {
                val task = start(id, this)
                if (task == null) {
                    finish()
                    return
                }
                handle.value = task
                if (active.value[id] !== this) cancel()
            } catch (error: Throwable) {
                finish()
                throw error
            }
        }

        fun cancel() {
            handle.getAndUpdate { null }?.cancel()
        }

        private fun current() = read(id)?.takeIf { it.status == DownloadStatus.Downloading && active.value[id] === this }

        private fun finish(next: Attempt? = null): Boolean {
            val previous = active.getAndUpdate {
                when {
                    it[id] !== this -> it
                    next == null -> it - id
                    else -> it + (id to next)
                }
            }
            return previous[id] === this
        }

        override fun progress(received: Long, total: Long?) {
            val time = now()
            update(id) { transfer ->
                if (active.value[id] === this && transfer.status == DownloadStatus.Downloading) {
                    transfer.progress(received, total, time)
                } else {
                    transfer
                }
            }
        }

        override fun success(uri: String, total: Long?) {
            val time = now()
            if (finish()) updateActive { it.completed(uri, total, time) }
        }

        override fun failure(message: String) {
            val transfer = current()
            val retry = if (transfer != null && number < MAX_ATTEMPTS) Attempt(id, number + 1) else null
            if (!finish(retry) || transfer == null) return
            if (retry != null) {
                retry.launch()
            } else {
                val error = message.ifBlank(defaultError)
                val time = now()
                updateActive { it.failed(error, time) }
            }
        }

        override fun paused() {
            if (finish()) updateActive { it.paused() }
        }

        private fun updateActive(change: (DownloadTransfer) -> DownloadTransfer) {
            update(id) { if (it.status == DownloadStatus.Downloading) change(it) else it }
        }
    }

    private companion object {
        const val MAX_ATTEMPTS = 3
    }
}
