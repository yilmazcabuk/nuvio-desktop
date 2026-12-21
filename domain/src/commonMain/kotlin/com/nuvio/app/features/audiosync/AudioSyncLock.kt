package com.nuvio.app.features.audiosync

/** A synchronous critical section shared by decoder callbacks and background analysis. */
interface AudioSyncLock {
    fun <T> withLock(action: () -> T): T
}
