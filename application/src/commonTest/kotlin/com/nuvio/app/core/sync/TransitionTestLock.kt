package com.nuvio.app.core.sync

/** For tests that drive one synchronous transition at a time. */
internal object TransitionTestLock : TransitionLock {
    override fun <T> locked(action: () -> T): T = action()
}
