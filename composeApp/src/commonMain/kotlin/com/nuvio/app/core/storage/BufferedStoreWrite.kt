package com.nuvio.app.core.storage

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Persist the latest immutable snapshot at a bounded interval, even during continuous updates. */
internal class BufferedStoreWrite<T : Any>(
    private val scope: CoroutineScope,
    private val intervalMs: Long,
    private val write: (T) -> Unit,
) {
    private val lock = SynchronizedObject()
    private var pending: T? = null
    private var timer: Job? = null

    fun schedule(value: T) = synchronized(lock) {
        pending = value
        if (timer == null) {
            timer = scope.launch {
                delay(intervalMs)
                synchronized(lock) {
                    // A cancelled timer may have been waiting to acquire the lock during a flush.
                    if (timer === coroutineContext[Job]) {
                        timer = null
                        drain()
                    }
                }
            }
        }
    }

    fun flush(value: T? = null) = synchronized(lock) {
        timer?.cancel()
        timer = null
        if (value != null) pending = value
        drain()
    }

    fun discard() = synchronized(lock) {
        timer?.cancel()
        timer = null
        pending = null
    }

    private fun drain() {
        val snapshot = pending ?: return
        pending = null
        write(snapshot)
    }
}
