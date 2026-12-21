package com.nuvio.app.features.tracking

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

/** Provider registration replaces any previous observer for the same account service. */
class TrackingConnections(scope: CoroutineScope) {
    private val providers = MutableStateFlow<Map<TrackingProviderId, TrackingAuthProvider>>(emptyMap())

    @OptIn(ExperimentalCoroutinesApi::class)
    val connectedProviderIds: StateFlow<Set<TrackingProviderId>> = providers.flatMapLatest { registered ->
        val sources = registered.values.toList()
        if (sources.isEmpty()) return@flatMapLatest flowOf(emptySet<TrackingProviderId>())
        combine(sources.map { it.isAuthenticated }) { connected ->
            buildSet {
                connected.forEachIndexed { index, active ->
                    if (active) add(sources[index].providerId)
                }
            }
        }
    }.stateIn(scope, SharingStarted.Eagerly, emptySet())

    fun register(provider: TrackingAuthProvider) {
        providers.update { it + (provider.descriptor.id to provider) }
    }

    fun provider(id: TrackingProviderId): TrackingAuthProvider? = providers.value[id]

    fun ensureLoaded() {
        providers.value.values.forEach(TrackingAuthProvider::ensureLoaded)
    }

    fun isAuthenticated(id: TrackingProviderId): Boolean =
        provider(id)?.also(TrackingAuthProvider::ensureLoaded)?.isAuthenticated?.value == true

    fun connectedSnapshot(): Set<TrackingProviderId> {
        ensureLoaded()
        return providers.value.values.filter { it.isAuthenticated.value }.mapTo(linkedSetOf()) { it.descriptor.id }
    }

    fun providersWith(capability: TrackingCapability): List<TrackingAuthProvider> =
        providers.value.values
            .filter { capability in it.descriptor.capabilities }
            .sortedBy { it.descriptor.id.ordinal }

    fun <T> connectedPorts(
        candidates: List<Pair<TrackingProviderId, T>>,
        capability: TrackingCapability,
    ): List<T> = candidates.asSequence()
        .filter { (id, _) ->
            val provider = provider(id) ?: return@filter false
            capability in provider.descriptor.capabilities &&
                provider.also(TrackingAuthProvider::ensureLoaded).isAuthenticated.value
        }
        .sortedBy { (id, _) -> id.ordinal }
        .map { (_, port) -> port }
        .toList()
}
