package com.nuvio.app.features.watched

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ResolveWatchedSeriesTest {
    @Test
    fun partialFailuresPreserveOrderAndCancellationIsPropagated() = runTest {
        val result = resolveWatchedSeries(setOf("a", "b"), { if (it == "a") error("missing") else it }) { it to true }
        assertEquals(listOf(null, "b" to true), result)
        assertFailsWith<CancellationException> {
            resolveWatchedSeries<String>(setOf("a"), { throw CancellationException() }) { it to false }
        }
    }
}
