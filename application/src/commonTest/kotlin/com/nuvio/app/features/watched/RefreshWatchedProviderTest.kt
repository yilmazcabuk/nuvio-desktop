package com.nuvio.app.features.watched

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking

class RefreshWatchedProviderTest {
    @Test
    fun providerRefreshFailure_isContainedWithoutReplacingState() = runBlocking {
        val failure = IllegalStateException("rate limited")
        var observedFailure: Throwable? = null

        val result = watchedProviderRefreshOrNull(
            refresh = { throw failure },
            onFailure = { observedFailure = it },
        )

        assertNull(result)
        assertEquals(failure, observedFailure)
    }

    @Test
    fun providerRefreshCancellation_isNotContained() = runBlocking {
        assertFailsWith<CancellationException> {
            watchedProviderRefreshOrNull(
                refresh = { throw CancellationException("cancelled") },
                onFailure = {},
            )
        }
        Unit
    }

}
