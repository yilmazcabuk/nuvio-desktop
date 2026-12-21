package com.nuvio.app.features.library

import com.nuvio.app.features.tracking.TrackingLibraryProvider
import com.nuvio.app.features.tracking.TrackingLibraryTab
import com.nuvio.app.features.tracking.TrackingMembershipApplyResult
import com.nuvio.app.features.tracking.TrackingMembershipResolution
import com.nuvio.app.features.tracking.TrackingProviderId
import kotlinx.coroutines.CancellationException

class EditLibraryMembership(
    private val providers: () -> List<TrackingLibraryProvider>,
    private val selectedProvider: () -> TrackingLibraryProvider?,
    private val currentProfile: () -> Int,
    private val contains: (LibraryItem) -> Boolean,
    private val save: (LibraryItem) -> Unit,
    private val remove: (LibraryItem) -> Unit,
    private val toggleLocal: (LibraryItem) -> TrackingMembershipApplyResult,
    private val publish: () -> Unit,
    private val unsupportedTitle: suspend () -> String,
    private val reportFailure: (TrackingProviderId, Throwable) -> Unit,
) {
    suspend fun toggle(
        item: LibraryItem,
        confirmedRemovalProviders: Set<TrackingProviderId>,
    ): TrackingMembershipApplyResult {
        selectedProvider()?.let { provider ->
            if (item.isServerItem) throw IllegalStateException(unsupportedTitle())
            val providerMembership = provider.membership(item)
            val desiredMembership = provider.toggledDefaultMembership(providerMembership)

            return applyMembershipChanges(
                item = item,
                desiredMembership = desiredMembership,
                confirmedRemovalProviders = confirmedRemovalProviders,
                targetProviderIds = setOf(provider.providerId),
                updateLocal = false,
            )
        }

        return toggleLocal(item)
    }

    suspend fun getMembershipSnapshot(item: LibraryItem): Map<String, Boolean> {
        val inLocal = contains(item)
        val memberships = linkedMapOf<String, Boolean>()
        if (!item.isServerItem) {
            providers().forEach { provider ->
                memberships += provider.membership(item)
            }
        }
        return libraryMembershipWithLocal(inLocal = inLocal, providerMembership = memberships)
    }

    suspend fun applyMembershipChanges(
        item: LibraryItem,
        desiredMembership: Map<String, Boolean>,
        confirmedRemovalProviders: Set<TrackingProviderId>,
        targetProviderIds: Set<TrackingProviderId>? = null,
        updateLocal: Boolean = true,
    ): TrackingMembershipApplyResult {
        val localDesired = desiredMembership[LOCAL_LIBRARY_LIST_KEY] == true
        val currentlyInLocal = contains(item)
        val profileId = currentProfile()
        val requestedChanges = providers()
            .filter { provider -> targetProviderIds == null || provider.providerId in targetProviderIds }
            .mapNotNull { provider ->
                val providerListKeys = provider.snapshot().tabs.mapTo(mutableSetOf(), TrackingLibraryTab::key)
                val providerMembership = desiredMembership.filterKeys(providerListKeys::contains)
                providerMembership.takeIf { membership -> membership.isNotEmpty() }?.let { membership ->
                    provider to membership
                }
            }
        if (item.isServerItem && requestedChanges.any { (_, membership) -> membership.values.any { it } }) {
            throw IllegalStateException(unsupportedTitle())
        }
        val providerChanges = if (item.isServerItem) emptyList() else requestedChanges
        val requiredConfirmations = providerChanges.mapNotNull { (provider, providerMembership) ->
            provider.membershipRemovalConfirmation(item, providerMembership)
                ?.takeUnless { confirmation -> confirmation.providerId in confirmedRemovalProviders }
        }

        if (requiredConfirmations.isNotEmpty()) {
            return TrackingMembershipApplyResult(
                requiredRemovalConfirmations = requiredConfirmations,
            )
        }
        if (updateLocal && localDesired != currentlyInLocal) {
            if (localDesired) {
                save(item)
            } else {
                remove(item)
            }
        }

        var firstFailure: Throwable? = null
        val resolutions = mutableListOf<TrackingMembershipResolution>()
        providerChanges.forEach { (provider, providerMembership) ->
            try {
                provider.applyMembership(
                    profileId = profileId,
                    item = item,
                    desiredMembership = providerMembership,
                    destructiveRemovalConfirmed = provider.providerId in confirmedRemovalProviders,
                )?.let(resolutions::add)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                if (firstFailure == null) firstFailure = error
                reportFailure(provider.providerId, error)
            }
        }
        publish()
        firstFailure?.let { throw it }
        return TrackingMembershipApplyResult(resolutions = resolutions)
    }

    suspend fun removeFromList(
        item: LibraryItem,
        listKey: String,
        confirmedRemovalProviders: Set<TrackingProviderId>,
    ): TrackingMembershipApplyResult {
        val targetProvider = providers()
            .firstOrNull { provider -> provider.snapshot().tabs.any { tab -> tab.key == listKey } }
        val currentMembership = if (listKey == LOCAL_LIBRARY_LIST_KEY) {
            mapOf(LOCAL_LIBRARY_LIST_KEY to contains(item))
        } else {
            targetProvider?.membership(item).orEmpty()
        }
        val desiredMembership = libraryMembershipWithRemovedList(
            currentMembership = currentMembership,
            listKey = listKey,
        )
        return applyMembershipChanges(
            item = item,
            desiredMembership = desiredMembership,
            confirmedRemovalProviders = confirmedRemovalProviders,
            targetProviderIds = targetProvider?.let { provider -> setOf(provider.providerId) }.orEmpty(),
            updateLocal = listKey == LOCAL_LIBRARY_LIST_KEY,
        )
    }
}
