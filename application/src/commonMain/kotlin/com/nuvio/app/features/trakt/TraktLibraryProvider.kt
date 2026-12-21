package com.nuvio.app.features.trakt

import com.nuvio.app.features.library.LibraryItem
import com.nuvio.app.features.library.LibrarySection
import com.nuvio.app.features.tracking.TrackingLibraryProvider
import com.nuvio.app.features.tracking.TrackingLibrarySnapshot
import com.nuvio.app.features.tracking.TrackingLibraryTab
import com.nuvio.app.features.tracking.TrackingLibraryTabKind
import com.nuvio.app.features.tracking.TrackingMembershipResolution
import com.nuvio.app.features.tracking.TrackingProviderId
import com.nuvio.app.features.tracking.TrackingRefreshIntent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class TraktLibraryProvider(private val session: TraktLibrarySession) : TrackingLibraryProvider {
    override val providerId: TrackingProviderId = TrackingProviderId.TRAKT
    override val changes: Flow<Unit> = session.state.map { Unit }
    override val connectionRefreshIntent: TrackingRefreshIntent = TrackingRefreshIntent.INVALIDATED

    override fun ensureLoaded() = session.ensureLoaded()

    override fun prepare() = session.preloadListTabsAsync()

    override fun onProfileChanged() = session.onProfileChanged()

    override fun clearLocalState() = session.clearLocalState()

    override suspend fun refresh(intent: TrackingRefreshIntent) = when (intent) {
        TrackingRefreshIntent.AUTOMATIC -> session.ensureFresh()
        TrackingRefreshIntent.USER_INITIATED,
        TrackingRefreshIntent.INVALIDATED,
        -> session.refreshNow()
    }

    override fun snapshot(): TrackingLibrarySnapshot {
        val state = session.state.value
        return TrackingLibrarySnapshot(
            items = state.allItems,
            sections = state.listTabs.mapNotNull { tab ->
                state.entriesByList[tab.key]
                    .orEmpty()
                    .takeIf(List<LibraryItem>::isNotEmpty)
                    ?.let { items ->
                        LibrarySection(
                            type = tab.key,
                            displayTitle = tab.title,
                            items = items,
                        )
                    }
            },
            tabs = state.listTabs.map(TraktLibraryList::toTrackingLibraryTab),
            hasLoaded = state.hasLoaded,
            isLoading = state.isLoading,
            errorMessage = state.errorMessage,
        )
    }

    override fun contains(contentId: String, contentType: String?): Boolean {
        if (contentType != null) return session.isInAnyList(contentId, contentType)
        val item = find(contentId) ?: return false
        return session.isInAnyList(item.id, item.type)
    }

    override fun find(contentId: String): LibraryItem? =
        session.state.value.allItems.firstOrNull { item -> item.id == contentId }

    override suspend fun membership(item: LibraryItem): Map<String, Boolean> =
        session.membership(item)

    override fun toggledDefaultMembership(
        currentMembership: Map<String, Boolean>,
    ): Map<String, Boolean> {
        val watchlistKey = snapshot().tabs
            .firstOrNull { tab -> tab.kind == TrackingLibraryTabKind.WATCHLIST }
            ?.key
            ?: return currentMembership
        return toggledTraktWatchlistMembership(currentMembership, watchlistKey)
    }

    override suspend fun applyMembership(
        profileId: Int,
        item: LibraryItem,
        desiredMembership: Map<String, Boolean>,
        destructiveRemovalConfirmed: Boolean,
    ): TrackingMembershipResolution? {
        session.applyMembershipChanges(
            item = item,
            desired = desiredMembership,
        )
        return null
    }
}

private fun TraktLibraryList.toTrackingLibraryTab(): TrackingLibraryTab =
    TrackingLibraryTab(
        key = key,
        title = title,
        providerId = TrackingProviderId.TRAKT,
        kind = if (isWatchlist) TrackingLibraryTabKind.WATCHLIST else TrackingLibraryTabKind.PERSONAL,
    )
