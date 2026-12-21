package com.nuvio.app.features.home

import com.nuvio.app.features.watching.domain.WatchingContentRef
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ResolveHomeNextUpTest {
    private fun seed(id: Int) = CompletedSeriesCandidate(WatchingContentRef("series", "$id"), 1, 1, 0L)

    @Test
    fun initialShelfPublishesBeforeTheDeferredBatchAndConcurrencyIsBounded() = runTest {
        var running = 0
        var peak = 0
        val sizes = mutableListOf<Int>()
        val retry = resolveHomeNextUp<String>(
            timeSource = testScheduler.timeSource,
            candidates = (1..35).map(::seed),
            cached = emptyMap(),
            resolve = { candidate ->
                if (candidate.content.id == "33") assertEquals(32, sizes.last())
                running++
                peak = maxOf(peak, running)
                delay(10)
                running--
                NextUpResolution.Found(candidate.content.id)
            },
        ) { resolved, _ -> sizes += resolved.size }
        assertFalse(retry)
        assertEquals(4, peak)
        assertEquals(35, sizes.last())
    }

    @Test
    fun cacheHitsAreSkippedAndTransientFailuresDoNotInvalidateThem() = runTest {
        val retry = resolveHomeNextUp(
            timeSource = testScheduler.timeSource,
            candidates = (1..4).map(::seed),
            cached = mapOf("1" to "cached"),
            resolve = { candidate ->
                when (candidate.content.id) {
                    "1" -> NextUpResolution.Found("unexpected replacement")
                    "2" -> NextUpResolution.Found("new")
                    "3" -> NextUpResolution.None
                    else -> error("unavailable")
                }
            },
        ) { resolved, conclusive ->
            assertEquals(mapOf("1" to "cached", "2" to "new"), resolved)
            assertEquals(setOf("1", "2", "3"), conclusive)
        }
        assertTrue(retry)
        assertEquals(1_500L, nextUpRetryDelayMs(0))
        assertEquals(6_000L, nextUpRetryDelayMs(2))
        assertEquals(null, nextUpRetryDelayMs(3))
    }

    @Test
    fun independentlyCancelledLookupsDoNotLeaveTheBatchWaiting() = runTest {
        assertFailsWith<CancellationException> {
            resolveHomeNextUp<String>(
                timeSource = testScheduler.timeSource,
                candidates = listOf(seed(1)),
                cached = emptyMap(),
                resolve = { throw CancellationException() },
            ) { _, _ -> error("unexpected publish") }
        }
    }
}
