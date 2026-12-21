package com.nuvio.app.features.party

import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark

/** Tracks the grace period after a resume and members skipped after a timeout. */
class CoordinatePartyPlayback(
    private val clock: PartyClock,
    private val publish: suspend (paused: Boolean, positionMs: Long, rate: Float, waiting: Boolean) -> Unit,
) {
    private var waitStartedAt: TimeMark? = null
    private var resumedAt: TimeMark? = null
    private val ignoredWaiting = mutableSetOf<String>()

    fun reset() {
        mediaChanged()
        resumedAt = null
    }

    fun mediaChanged() {
        ignoredWaiting.clear()
        waitStartedAt = null
    }

    fun stopIgnoring(memberId: String) {
        ignoredWaiting.remove(memberId)
    }

    fun resumed(party: PartyRoom, wasWaiting: Boolean) {
        resumedAt = clock.mark()
        if (wasWaiting) ignoredWaiting += PartySync.waitingMemberIds(party, emptySet())
    }

    fun clearWait() {
        waitStartedAt = null
    }

    suspend fun tick(party: PartyRoom, playback: PartyPlayback?) {
        if (!party.connected) return
        if (PartySync.coordinatorId(party) != party.memberId) {
            clearWait()
            return
        }
        if (playback == null || playback.mediaKey != null && playback.mediaKey != party.mediaKey) return
        val waiting = PartySync.waitingMemberIds(party, ignoredWaiting)
        if (!playback.paused) {
            val graceOver = resumedAt?.let { it.elapsedNow() > RESUME_GRACE } ?: true
            if (waiting.isNotEmpty() && graceOver) {
                publish(true, PartySync.expectedPositionMs(playback, clock.nowMs()), playback.rate, true)
                waitStartedAt = clock.mark()
            }
        } else if (playback.waiting) {
            val started = waitStartedAt ?: clock.mark().also { waitStartedAt = it }
            if (waiting.isEmpty() || started.elapsedNow() > WAIT_LIMIT) {
                ignoredWaiting += waiting
                publish(false, playback.positionMs, playback.rate, false)
            }
        }
    }

    private companion object {
        val RESUME_GRACE = 3.seconds
        val WAIT_LIMIT = 15.seconds
    }
}
