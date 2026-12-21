package com.nuvio.app.features.audiosync.asr

import com.nuvio.app.features.audiosync.PlatformAudioSyncLock
import com.nuvio.app.features.audiosync.SpeechTimeline
import com.nuvio.app.features.audiosync.audioSyncNanoTime
import com.nuvio.app.features.audiosync.startAudioSyncThread

internal val platformSpeechRuntime = SpeechRecognitionRuntime(
    newLock = ::PlatformAudioSyncLock,
    nanoTime = ::audioSyncNanoTime,
    startWorker = { body -> startAudioSyncThread("NuvioAsrSync", body) },
)

internal fun AsrSyncEngine(
    timeline: SpeechTimeline,
    onLock: (AsrLock) -> Unit,
    log: (String) -> Unit = {},
    workerSetup: () -> Unit = {},
): AsrSyncEngine = AsrSyncEngine(platformSpeechRuntime, timeline, onLock, log, workerSetup)

internal fun ReferenceSubtitle(
    key: String,
    cues: List<Triple<Long, Long, String>>,
    bridge: BridgeFit?,
): ReferenceSubtitle = ReferenceSubtitle(key, cues, bridge, PlatformAudioSyncLock())
