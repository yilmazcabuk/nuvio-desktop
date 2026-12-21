package com.nuvio.app.features.audiosync

import kotlin.time.TimeSource

private val monotonicOrigin = TimeSource.Monotonic.markNow()

internal fun audioSyncNanoTime(): Long = monotonicOrigin.elapsedNow().inWholeNanoseconds

internal expect fun startAudioSyncThread(name: String, body: () -> Unit)

internal expect fun audioSyncIso3Language(value: String, code: String): String?
