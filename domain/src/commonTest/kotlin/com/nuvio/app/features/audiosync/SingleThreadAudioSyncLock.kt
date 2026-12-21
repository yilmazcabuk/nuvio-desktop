package com.nuvio.app.features.audiosync

/** Deterministic signal processing tests replay one producer and consumer in order. */
internal object SingleThreadAudioSyncLock : AudioSyncLock {
    override fun <T> withLock(action: () -> T): T = action()
}
