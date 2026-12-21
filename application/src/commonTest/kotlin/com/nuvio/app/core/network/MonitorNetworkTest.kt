package com.nuvio.app.core.network

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class MonitorNetworkTest {
    @Test
    fun privateServerNeverCallsPublicProbes() = runTest {
        for (reachable in listOf(true, false)) {
            val probes = NetworkProbes(NetworkTarget.PrivateServer, { reachable }, { error("unexpected public probe") })
            val expected = if (reachable) NetworkCondition.Online else NetworkCondition.ServersUnreachable
            assertEquals(expected, probes.check())
        }
    }

    @Test
    fun hostedServiceChecksInternetFirstAndPublicServerOnlyOnFailure() = runTest {
        val offline = NetworkProbes(NetworkTarget.HostedService, { error("offline") }, { false })
        assertEquals(NetworkCondition.NoInternet, offline.check())
        val online = NetworkProbes(NetworkTarget.PublicServer, { true }, { error("already reached backend") })
        assertEquals(NetworkCondition.Online, online.check())
        val unreachable = NetworkProbes(NetworkTarget.PublicServer, { false }, { true })
        assertEquals(NetworkCondition.ServersUnreachable, unreachable.check())
        val disconnected = NetworkProbes(NetworkTarget.PublicServer, { false }, { false })
        assertEquals(NetworkCondition.NoInternet, disconnected.check())
    }

    @Test
    fun simultaneousRequestsQueueOneForcedCheckAndConfirmAnOfflineResult() = runTest {
        var attempts = 0
        val ready = CompletableDeferred<Boolean>()
        val monitor = MonitorNetwork(this) {
            NetworkProbes(
                NetworkTarget.PrivateServer,
                backend = { if (++attempts == 1) ready.await() else attempts != 2 },
                internet = { error("private server") },
            )
        }
        monitor.ensureStarted()
        monitor.requestRefresh()
        testScheduler.runCurrent()
        assertEquals(1, attempts)
        assertEquals(NetworkCondition.Checking, monitor.uiState.value.condition)
        monitor.requestRefresh(force = true, confirmFailures = true)
        monitor.requestRefresh(force = true)
        ready.complete(true)
        testScheduler.runCurrent()
        assertEquals(2, attempts)
        assertEquals(NetworkCondition.Online, monitor.uiState.value.condition)
        testScheduler.advanceUntilIdle()
        assertEquals(3, attempts)
        assertEquals(2_000, testScheduler.currentTime)
        assertEquals(NetworkCondition.Online, monitor.uiState.value.condition)
    }
}
