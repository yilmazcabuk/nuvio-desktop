package com.nuvio.app.features.tracking

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

object TrackingProviderRegistry {
    private val lock = SynchronizedObject()
    private val connections = TrackingConnections(CoroutineScope(SupervisorJob() + Dispatchers.Default))
    private val profileStores = mutableSetOf<TrackingProfileStore>()
    private val listWriters = mutableMapOf<TrackingProviderId, TrackingListWriter>()
    private val historyWriters = mutableMapOf<TrackingProviderId, TrackingHistoryWriter>()
    private val scrobblers = mutableMapOf<TrackingProviderId, TrackingScrobbler>()
    private val libraryProviders = mutableMapOf<TrackingProviderId, TrackingLibraryProvider>()
    private val watchedProviders = mutableMapOf<TrackingProviderId, TrackingWatchedProvider>()
    private val progressProviders = mutableMapOf<TrackingProviderId, TrackingProgressProvider>()
    private val ratingProviders = mutableMapOf<TrackingProviderId, TrackingRatingProvider>()

    val connectedProviderIds: StateFlow<Set<TrackingProviderId>> = connections.connectedProviderIds

    fun register(provider: TrackingAuthProvider) {
        registerProfileStore(provider)
        connections.register(provider)
    }

    fun registerProfileStore(store: TrackingProfileStore) = synchronized(lock) {
        profileStores += store
    }

    fun registerListWriter(writer: TrackingListWriter) = synchronized(lock) {
        listWriters[writer.providerId] = writer
    }

    fun registerHistoryWriter(writer: TrackingHistoryWriter) = synchronized(lock) {
        historyWriters[writer.providerId] = writer
    }

    fun registerScrobbler(scrobbler: TrackingScrobbler) = synchronized(lock) {
        scrobblers[scrobbler.providerId] = scrobbler
    }

    fun registerLibraryProvider(provider: TrackingLibraryProvider) = synchronized(lock) {
        libraryProviders[provider.providerId] = provider
    }

    fun registerWatchedProvider(provider: TrackingWatchedProvider) = synchronized(lock) {
        watchedProviders[provider.providerId] = provider
    }

    fun registerProgressProvider(provider: TrackingProgressProvider) = synchronized(lock) {
        progressProviders[provider.providerId] = provider
    }

    fun registerRatingProvider(provider: TrackingRatingProvider) = synchronized(lock) {
        ratingProviders[provider.providerId] = provider
    }

    fun authProvider(id: TrackingProviderId) = connections.provider(id)

    fun isAuthenticated(id: TrackingProviderId): Boolean = connections.isAuthenticated(id)

    fun connectedProviderIdsSnapshot(): Set<TrackingProviderId> = connections.connectedSnapshot()

    fun providersWith(capability: TrackingCapability) = connections.providersWith(capability)

    fun listWriter(id: TrackingProviderId): TrackingListWriter? = synchronized(lock) {
        listWriters[id]
    }

    fun historyWriter(id: TrackingProviderId): TrackingHistoryWriter? = synchronized(lock) {
        historyWriters[id]
    }

    fun scrobbler(id: TrackingProviderId): TrackingScrobbler? = synchronized(lock) {
        scrobblers[id]
    }

    fun libraryProvider(id: TrackingProviderId): TrackingLibraryProvider? = synchronized(lock) {
        libraryProviders[id]
    }

    fun libraryProviders(): List<TrackingLibraryProvider> = synchronized(lock) {
        libraryProviders.entries
            .sortedBy { (id, _) -> id.ordinal }
            .map { (_, provider) -> provider }
    }

    fun watchedProvider(id: TrackingProviderId): TrackingWatchedProvider? = synchronized(lock) {
        watchedProviders[id]
    }

    fun progressProvider(id: TrackingProviderId): TrackingProgressProvider? = synchronized(lock) {
        progressProviders[id]
    }

    fun progressProviders(): List<TrackingProgressProvider> = synchronized(lock) {
        progressProviders.entries
            .sortedBy { (id, _) -> id.ordinal }
            .map { (_, provider) -> provider }
    }

    fun ratingProvider(id: TrackingProviderId): TrackingRatingProvider? = synchronized(lock) {
        ratingProviders[id]
    }

    fun ratingProviders(): List<TrackingRatingProvider> = synchronized(lock) {
        ratingProviders.values.toList()
    }

    fun connectedListWriters(): List<TrackingListWriter> =
        connectedPorts(listWriters, TrackingCapability.LIBRARY_WRITE)

    fun connectedHistoryWriters(): List<TrackingHistoryWriter> =
        connectedPorts(historyWriters, TrackingCapability.WATCHED_WRITE)

    fun connectedScrobblers(): List<TrackingScrobbler> =
        connectedPorts(scrobblers, TrackingCapability.SCROBBLE)

    fun connectedLibraryProviders(): List<TrackingLibraryProvider> =
        connectedPorts(libraryProviders, TrackingCapability.LIBRARY_READ)

    fun connectedWatchedProviders(): List<TrackingWatchedProvider> =
        connectedPorts(watchedProviders, TrackingCapability.WATCHED_READ)

    fun connectedProgressProviders(): List<TrackingProgressProvider> =
        connectedPorts(progressProviders, TrackingCapability.PROGRESS_READ)

    fun handleAuthCallback(url: String): Boolean =
        providersWith(TrackingCapability.AUTHENTICATION)
            .any { provider -> provider.handleAuthCallback(url) }

    fun ensureLoaded() {
        connections.ensureLoaded()
    }

    fun onProfileChanged() {
        profileStoreSnapshot().forEach(TrackingProfileStore::onProfileChanged)
    }

    fun clearLocalState() {
        profileStoreSnapshot().forEach(TrackingProfileStore::clearLocalState)
    }

    fun removeStoredProfiles(profileIds: Iterable<Int>) {
        val stores = profileStoreSnapshot()
        profileIds.forEach { profileId ->
            stores.forEach { store -> store.removeStoredProfile(profileId) }
        }
    }

    private fun profileStoreSnapshot(): List<TrackingProfileStore> = synchronized(lock) {
        profileStores.toList()
    }

    private fun <T> connectedPorts(
        ports: Map<TrackingProviderId, T>,
        capability: TrackingCapability,
    ): List<T> {
        val candidates = synchronized(lock) { ports.entries.map { it.key to it.value } }
        return connections.connectedPorts(candidates, capability)
    }
}
