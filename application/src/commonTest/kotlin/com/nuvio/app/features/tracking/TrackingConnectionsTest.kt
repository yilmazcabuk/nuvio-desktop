package com.nuvio.app.features.tracking

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TrackingConnectionsTest {
    private class Account(id: TrackingProviderId, vararg capabilities: TrackingCapability) : TrackingAuthProvider {
        override val descriptor = TrackingProviderDescriptor(id, id.displayName, capabilities.toSet())
        override val isAuthenticated = MutableStateFlow(false)
        override fun ensureLoaded() = Unit
        override fun onProfileChanged() = Unit
        override fun clearLocalState() = Unit
        override fun removeStoredProfile(profileId: Int) = Unit
    }

    @Test
    fun observesReplacementsAndRoutesOnlyConnectedCapableProvidersInPriorityOrder() = runTest {
        val connections = TrackingConnections(backgroundScope)
        val trakt = Account(TrackingProviderId.TRAKT, TrackingCapability.SCROBBLE)
        val simkl = Account(TrackingProviderId.SIMKL, TrackingCapability.SCROBBLE)
        val other = Account(TrackingProviderId.MDBLIST, TrackingCapability.RATINGS)
        val accounts = listOf(simkl, other, trakt)
        val ports = accounts.map { it.providerId to it.providerId.displayName }
        accounts.forEach {
            connections.register(it)
            it.isAuthenticated.value = true
        }
        testScheduler.runCurrent()
        assertEquals(accounts.map { it.providerId }.toSet(), connections.connectedProviderIds.value)
        assertEquals(listOf("Trakt", "Simkl"), connections.connectedPorts(ports, TrackingCapability.SCROBBLE))

        connections.register(Account(TrackingProviderId.TRAKT, TrackingCapability.SCROBBLE))
        testScheduler.runCurrent()
        trakt.isAuthenticated.value = false
        testScheduler.runCurrent()
        trakt.isAuthenticated.value = true
        testScheduler.runCurrent()
        assertEquals(setOf(simkl.providerId, other.providerId), connections.connectedProviderIds.value)
        assertEquals(listOf("Simkl"), connections.connectedPorts(ports, TrackingCapability.SCROBBLE))
    }

    @Test
    fun concurrentRefreshesCoalesceOnlyWithinTheSameProfileGeneration() = runTest {
        val gate = TrackingRefreshGate()
        val release = CompletableDeferred<Unit>()
        val executed = mutableListOf<Long>()
        fun request(profile: Long) = async {
            gate.runIfNeeded(profile, { true }) {
                executed.add(profile)
                release.await()
            }
        }
        val first = request(1)
        val duplicate = request(1)
        val next = request(2)
        testScheduler.runCurrent()
        assertTrue(executed == listOf(1L))
        release.complete(Unit)
        assertEquals(TrackingRefreshGateOutcome.EXECUTED, first.await())
        assertEquals(TrackingRefreshGateOutcome.COALESCED, duplicate.await())
        assertEquals(TrackingRefreshGateOutcome.EXECUTED, next.await())
        assertEquals(listOf(1L, 2L), executed)
        assertEquals(TrackingRefreshGateOutcome.FRESHNESS_SKIPPED, gate.runIfNeeded(2, { false }) { error("Fresh") })
    }
}
