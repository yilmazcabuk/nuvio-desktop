package com.nuvio.app.core.sync

/** Serializes short synchronous updates that can race with account or profile changes. */
interface TransitionLock {
    fun <T> locked(action: () -> T): T
}
