package com.nuvio.app.core.sync

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

internal class LocalTransitionLock : TransitionLock {
    private val lock = SynchronizedObject()
    override fun <T> locked(action: () -> T): T = synchronized(lock) { action() }
}
