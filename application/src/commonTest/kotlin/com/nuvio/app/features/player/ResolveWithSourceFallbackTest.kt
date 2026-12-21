package com.nuvio.app.features.player

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class ResolveWithSourceFallbackTest {
    @Test
    fun stopsAfterTheConfiguredNumberOfAdditionalSources() = runTest {
        val run = resolveWithSourceFallback<Int, String, String>(
            first = 1,
            identity = Int::toString,
            maxSources = 2,
            resolve = { PlayerSourceResolveAttempt.Failed("failure $it") },
            nextCandidate = { failed, _ -> failed + 1 },
        )
        assertEquals("failure 3", run.failure)
        assertEquals(PlayerSourceFallbackTried(setOf("1", "2", "3"), attempts = 2), run.tried)
    }

    @Test
    fun successfulResolutionStopsFallbackAndIncludesAllTriedSources() = runTest {
        val run = resolveWithSourceFallback<Int, String, String>(
            first = 1,
            identity = Int::toString,
            maxSources = 5,
            resolve = {
                if (it == 1) PlayerSourceResolveAttempt.Failed("offline")
                else PlayerSourceResolveAttempt.Resolved("playable")
            },
            nextCandidate = { _, tried -> if ("1" in tried) 2 else null },
        )
        assertEquals("playable", run.resolved)
        assertEquals(PlayerSourceFallbackTried(setOf("1", "2"), attempts = 1), run.tried)
    }
}
