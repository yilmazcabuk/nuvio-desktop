package com.nuvio.app.features.audiosync

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

internal class PlatformAudioSyncLock : AudioSyncLock {
    private val lock = SynchronizedObject()
    override fun <T> withLock(action: () -> T): T = synchronized(lock) { action() }
}

internal fun SubtitleCandidatePool.Companion.languageKey(language: String?): String? =
    languageKey(language, ::audioSyncIso3Language)
