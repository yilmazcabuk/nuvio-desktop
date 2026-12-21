package com.nuvio.app.features.audiosync

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

sealed interface AudioSyncEvent {
    data object Confirmed : AudioSyncEvent
    data object Withdrawn : AudioSyncEvent
    data object Failed : AudioSyncEvent
    data class Unmatched(val playedMs: Long) : AudioSyncEvent
}

/** One subtitle's playback observations. The host serializes status delivery and polling. */
class MonitorAudioSync {
    private var applied: SubtitleSyncModel? = null
    private var pending: AudioSyncStatus? = null
    private var lockConfirmed = false
    private var unmatchedPlayedMs = 0L
    private var unmatchedReported = false

    fun report(status: AudioSyncStatus) {
        when (status) {
            is AudioSyncStatus.Synced, is AudioSyncStatus.Adjusted,
            AudioSyncStatus.Withdrawn, AudioSyncStatus.Failed -> pending = status
            else -> Unit
        }
    }

    suspend fun poll(
        currentModel: () -> SubtitleSyncModel?,
        apply: suspend (SubtitleSyncModel?) -> Unit,
        isCurrent: () -> Boolean,
        isConfirmed: () -> Boolean,
        isPlaying: () -> Boolean,
        notify: (AudioSyncEvent) -> Unit,
    ) {
        val model = currentModel()
        if (model !== applied) {
            applied = model
            apply(model)
            currentCoroutineContext().ensureActive()
        }
        if (!isCurrent()) return
        val status = pending
        pending = null
        when (status) {
            is AudioSyncStatus.Synced, is AudioSyncStatus.Adjusted -> {
                val latest = currentModel()
                if (latest != null && applied === latest) {
                    lockConfirmed = true
                    notify(AudioSyncEvent.Confirmed)
                } else if (latest != null) {
                    // A newer model arrived while its predecessor was being applied.
                    pending = status
                }
            }
            AudioSyncStatus.Withdrawn -> if (currentModel() == null && lockConfirmed) {
                lockConfirmed = false
                unmatchedPlayedMs = 0L
                unmatchedReported = false
                notify(AudioSyncEvent.Withdrawn)
            }
            AudioSyncStatus.Failed -> if (currentModel() == null) notify(AudioSyncEvent.Failed)
            else -> Unit
        }

        if (!unmatchedReported && !isConfirmed()) {
            if (isPlaying()) unmatchedPlayedMs += TICK_MS
            if (unmatchedPlayedMs >= UNMATCHED_REPORT_MS) {
                unmatchedReported = true
                notify(AudioSyncEvent.Unmatched(unmatchedPlayedMs))
            }
        }
    }

    companion object {
        const val TICK_MS = 250L
        private const val UNMATCHED_REPORT_MS = 5 * 60_000L
    }
}
