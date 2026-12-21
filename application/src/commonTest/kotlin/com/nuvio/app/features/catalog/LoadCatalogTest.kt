package com.nuvio.app.features.catalog

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class LoadCatalogTest {
    @Test
    fun concurrentReadersShareOnlyMatchingRequests() = runTest {
        val requests = mutableListOf<Boolean>()
        val response = CompletableDeferred<String>()
        val loader = LoadCatalog(this) { _, refresh ->
            requests.add(refresh)
            response.await()
        }
        val cancelled = async { loader("films", false) }
        val existing = async { loader("films", false) }
        val refresh = async { loader("films", true) }
        testScheduler.runCurrent()
        cancelled.cancel()
        assertEquals(listOf(false, true), requests)
        response.complete("result")
        assertEquals("result", existing.await())
        assertEquals("result", refresh.await())
    }

    @Test
    fun failedRequestsCanBeRetried() = runTest {
        var attempts = 0
        val loader = LoadCatalog(this) { _, _ ->
            attempts++
            if (attempts == 1) error("offline")
            "ok"
        }
        assertFailsWith<IllegalStateException> { loader("films", false) }
        assertEquals("ok", loader("films", false))
    }
}
