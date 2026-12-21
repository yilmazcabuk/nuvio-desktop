package com.nuvio.app.features.tracking

import kotlin.concurrent.Volatile
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class TrackingRefreshGateOutcome {
    COALESCED,
    EXECUTED,
    FRESHNESS_SKIPPED,
}

class TrackingRefreshGate {
    private val mutex = Mutex()
    // Writes are serialized by the mutex. Callers sample the sequence before waiting.
    @Volatile
    private var completionSequence = 0L
    private var lastCompletedProfileGeneration: Long? = null

    suspend fun runIfNeeded(
        profileGeneration: Long,
        shouldRun: () -> Boolean,
        block: suspend () -> Unit,
    ): TrackingRefreshGateOutcome {
        val observedSequence = completionSequence
        return mutex.withLock {
            if (
                completionSequence != observedSequence &&
                lastCompletedProfileGeneration == profileGeneration
            ) {
                return@withLock TrackingRefreshGateOutcome.COALESCED
            }
            if (!shouldRun()) return@withLock TrackingRefreshGateOutcome.FRESHNESS_SKIPPED

            try {
                block()
                TrackingRefreshGateOutcome.EXECUTED
            } finally {
                lastCompletedProfileGeneration = profileGeneration
                completionSequence++
            }
        }
    }
}
