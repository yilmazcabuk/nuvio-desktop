package com.nuvio.app.features.streams

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class SelectStreamWhenReadyTest {
    @Test
    fun boundedTimeoutWaitsForPendingDebridAndOnlySettlesOnce() = runTest {
        val decisions = mutableListOf<String?>()
        var ready = false
        val run = SelectStreamWhenReady(
            enabled = true,
            preferContinuation = false,
            streams = { listOf("candidate") },
            continuation = { null },
            sourcesLoaded = { false },
            evaluate = {
                if (ready) AutoPlayEvaluation("playable")
                else AutoPlayEvaluation(hasPendingDebridCandidate = true)
            },
            onDecision = { decisions += it.stream },
        )
        run.start(this, 1)?.join()
        assertEquals(emptyList(), decisions)
        ready = true
        run.streamsChanged()
        run.finish()
        assertEquals(listOf<String?>("playable"), decisions)
    }

    @Test
    fun exactContinuationWinsBeforeTheNormalSelectionWindow() = runTest {
        val decisions = mutableListOf<String?>()
        val run = SelectStreamWhenReady(
            enabled = true,
            preferContinuation = true,
            streams = { listOf("first", "same") },
            continuation = { it.last() },
            sourcesLoaded = { false },
            evaluate = { error("continuation already decided") },
            onDecision = { decisions += it.stream },
        )
        run.start(this, 5)
        run.finish()
        assertEquals(listOf<String?>("same"), decisions)
    }
}
