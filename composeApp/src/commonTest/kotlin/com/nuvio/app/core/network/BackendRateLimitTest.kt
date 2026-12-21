package com.nuvio.app.core.network

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

class BackendRateLimitTest {
    @Test
    fun `retry after supports seconds and HTTP dates`() {
        assertEquals(30_000L, retryAfterDelayMillis("30", nowEpochMs = 0L))
        assertEquals(
            10_000L,
            retryAfterDelayMillis(
                retryAfterHeader = "Wed, 21 Oct 2015 07:28:00 GMT",
                nowEpochMs = 1_445_412_470_000L,
            ),
        )
        assertEquals(1_000L, retryAfterDelayMillis("invalid", nowEpochMs = 0L))
    }

    @Test
    fun `coordinator delays requests until the longest cooldown expires`() = runBlocking {
        var now = 1_000L
        val waits = mutableListOf<Long>()
        val coordinator = BackendRateLimitCoordinator(
            currentTimeMillis = { now },
            pause = { waitMs ->
                waits += waitMs
                now += waitMs
            },
        )

        coordinator.record("2")
        coordinator.record("5")
        coordinator.record("1")
        coordinator.awaitPermission()

        assertEquals(listOf(5_000L), waits)
    }
}
