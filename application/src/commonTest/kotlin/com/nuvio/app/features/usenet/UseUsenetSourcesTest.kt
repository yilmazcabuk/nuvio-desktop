package com.nuvio.app.features.usenet

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest

class UseUsenetSourcesTest {
    @Test fun invalidSettingsSkipTheProbeAndNetworkErrorsDoNotEscape() = runTest {
        var probes = 0
        assertFalse(verifyUsenetIndexer({ error("Invalid URL") }) { probes++ })
        assertEquals(0, probes)
        assertFalse(verifyUsenetIndexer({}) { error("Request failed") })
        assertTrue(verifyUsenetIndexer({}) { probes++ })
        assertEquals(1, probes)
    }

    @Test fun cancellingAnIndexerCheckDoesNotReportFailure() = runTest {
        val cancellation = CancellationException("cancelled")
        assertSame(cancellation, assertFailsWith<CancellationException> {
            verifyUsenetIndexer({}) { throw cancellation }
        })
    }

    @Test fun onlyReadySearchesPrewarmAndTheyDoSoBeforeCollection() = runTest {
        val calls = mutableListOf<String>()
        fun search(engine: Boolean, sources: Boolean) =
            searchUsenetSources(engine, sources, prewarm = { calls += "prewarm" }) {
                calls += "search"
                flowOf("answer")
            }
        assertTrue(search(false, true).toList().isEmpty())
        assertTrue(search(true, false).toList().isEmpty())
        assertTrue(calls.isEmpty())
        val result = search(true, true)
        assertEquals(listOf("prewarm", "search"), calls)
        assertEquals(listOf("answer"), result.toList())
    }

    @Test fun missingOrUnplayableReleasesDoNotLookUpAnIndexer() {
        fun restore(value: String?) = restoreUsenetRelease(
            stream = value, series = true,
            unplayable = { it == "failed" },
            indexerId = { error("unexpected lookup") },
            remember = { _, _, _ -> error("unexpected attribution") },
        )
        assertNull(restore(null))
        assertNull(restore("failed"))
    }

    @Test fun onlyKnownIndexersReceiveCreditForRestoredReleases() {
        val credited = mutableListOf<Triple<String, String, ContentKind>>()
        fun restore(series: Boolean, indexer: String?) = restoreUsenetRelease(
            stream = "release", series = series,
            unplayable = { false },
            indexerId = { indexer },
            remember = { stream, id, kind -> credited += Triple(stream, id, kind) },
        )
        assertEquals("release", restore(false, null))
        assertEquals("release", restore(false, "movie source"))
        assertEquals("release", restore(true, "show source"))
        assertEquals(listOf(
            Triple("release", "movie source", ContentKind.MOVIE),
            Triple("release", "show source", ContentKind.SHOW),
        ), credited)
    }
}
