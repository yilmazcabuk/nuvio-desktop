package com.nuvio.app.features.tracking

import kotlinx.coroutines.flow.StateFlow

interface TrackingProfileStore {
    val providerId: TrackingProviderId

    fun onProfileChanged()
    fun clearLocalState()
    fun removeStoredProfile(profileId: Int)
}

interface TrackingAuthProvider : TrackingProfileStore {
    val descriptor: TrackingProviderDescriptor
    val accountGeneration: Long
        get() = 0L
    val isAuthenticated: StateFlow<Boolean>
    override val providerId: TrackingProviderId
        get() = descriptor.id

    fun ensureLoaded()
    fun handleAuthCallback(url: String): Boolean = false
}

interface TrackingListManager {
    val capabilities: TrackingListManagementCapabilities
    suspend fun createList(name: String, description: String?, privacy: LibraryListPrivacy)
    suspend fun updateList(key: String, name: String, description: String?, privacy: LibraryListPrivacy)
    suspend fun deleteList(key: String)
    suspend fun reorderLists(keys: List<String>) {
        throw UnsupportedOperationException("This provider does not support list reordering")
    }
}

interface TrackingListWriter {
    val providerId: TrackingProviderId

    suspend fun moveToList(
        profileId: Int,
        items: Collection<TrackingMediaReference>,
        destination: TrackingListStatus,
    ): TrackingMutationResult

    suspend fun removeFromList(
        profileId: Int,
        items: Collection<TrackingMediaReference>,
    ): TrackingMutationResult
}

interface TrackingHistoryWriter {
    val providerId: TrackingProviderId

    suspend fun addToHistory(
        profileId: Int,
        items: Collection<TrackingHistoryItem>,
    ): TrackingMutationResult

    suspend fun removeFromHistory(
        profileId: Int,
        items: Collection<TrackingMediaReference>,
    ): TrackingMutationResult
}

interface TrackingScrobbler {
    val providerId: TrackingProviderId
    val seekScrobblePolicy: TrackingSeekScrobblePolicy
        get() = TrackingSeekScrobblePolicy.NONE

    suspend fun scrobble(
        profileId: Int,
        action: TrackingScrobbleAction,
        event: TrackingScrobbleEvent,
    )
}
