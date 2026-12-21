package com.nuvio.app.features.usenet

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException

class TuneProviderTest {
    private class Measurements(val limit: Int) : ProviderMeasurements {
        var held = 0
        var released = false
        override val readings = mutableListOf<TuneReading>()
        override val failure: TuneFailure? = null
        override val downloadedBytes: Long get() = readings.size * 100L

        override fun probe(count: Int) = List(count) {
            if (held >= limit) UsenetProviderTestResult.REFUSED
            else UsenetProviderTestResult.SUCCESS.also { held++ }
        }

        override fun releaseProbe() {
            held = 0
            released = true
        }

        override fun measure(phase: TuneProgress.Phase, port: Int, tls: Boolean, connections: Int): TuneReading {
            check(released)
            return TuneReading(port, tls, connections, connections * 2.0).also(readings::add)
        }
    }

    @Test fun limitsAreConfirmedBeforeMeasuring() {
        val run = Measurements(13)
        val result = assertIs<TuneOutcome.Success>(run.tuneProvider(20, 119, false, {}, { run.released })).result
        assertEquals(13, result.limit)
        assertEquals(14, result.tried)
        assertEquals(12, result.connections)
        assertEquals(listOf(8, 4, 8, 12), result.readings.map { it.connections })
        assertEquals(400L, result.downloadedBytes)
    }

    @Test fun failureOpeningAnySessionDoesNotRunMeasurements() {
        val run = Measurements(0)
        val result = run.tuneProvider(10, 563, true, {}, { error("No session") })
        assertEquals(TuneOutcome.Failed(TuneFailure.CONNECT, UsenetProviderTestResult.REFUSED), result)
        assertTrue(run.released)
        assertTrue(run.readings.isEmpty())
    }

    @Test fun cancellationReleasesHeldConnections() {
        val run = Measurements(12)
        assertFailsWith<CancellationException> {
            run.tuneProvider(10, 563, true, { if (it > 0) throw CancellationException() }, { true })
        }
        assertEquals(0, run.held)
        assertTrue(run.released)
    }
}
