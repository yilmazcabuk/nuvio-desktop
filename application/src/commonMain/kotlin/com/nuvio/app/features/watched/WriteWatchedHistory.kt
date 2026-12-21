package com.nuvio.app.features.watched

import com.nuvio.app.features.tracking.TrackingProviderId
import com.nuvio.app.features.tracking.TrackingWatchedProvider
import com.nuvio.app.features.tracking.WatchProgressSource
import com.nuvio.app.features.watching.sync.WatchedSyncAdapter
import kotlinx.coroutines.CancellationException

/** Server-native titles never enter the Nuvio or tracker history feeds. */
class WriteWatchedHistory(
    private val nuvio: () -> WatchedSyncAdapter,
    private val trackers: () -> List<TrackingWatchedProvider>,
    private val isServerItem: (WatchedItem) -> Boolean,
    private val markServer: suspend (Collection<WatchedItem>, Boolean) -> Unit,
    private val onFailure: (TrackingProviderId?, Throwable) -> Unit,
) {
    suspend fun push(
        profileId: Int,
        items: Collection<WatchedItem>,
        trackerHistorySync: WatchedTrackerHistorySync,
        source: WatchProgressSource,
    ): WatchedPushOutcome = write(
        items, source, played = true, mirror = trackerHistorySync == WatchedTrackerHistorySync.Mirror,
    ) { adapter, external -> adapter.push(profileId, external) }

    suspend fun delete(
        profileId: Int,
        items: Collection<WatchedItem>,
        source: WatchProgressSource,
    ) {
        write(items, source, played = false, mirror = true) { adapter, external ->
            adapter.delete(profileId, external)
        }
    }

    private suspend fun write(
        items: Collection<WatchedItem>,
        source: WatchProgressSource,
        played: Boolean,
        mirror: Boolean,
        perform: suspend (WatchedSyncAdapter, List<WatchedItem>) -> Unit,
    ): WatchedPushOutcome {
        val (server, external) = items.partition(isServerItem)
        if (mirror) markServer(server, played)
        if (external.isEmpty()) return WatchedPushOutcome(nuvioSyncSucceeded = true)

        suspend fun attempt(adapter: WatchedSyncAdapter, id: TrackingProviderId?): Boolean = try {
            perform(adapter, external)
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            onFailure(id, error)
            false
        }

        val synced = source.providerId == null && attempt(nuvio(), null)
        val succeeded = linkedSetOf<TrackingProviderId>()
        if (mirror) trackers().forEach { tracker ->
            if (attempt(tracker, tracker.providerId)) succeeded += tracker.providerId
        }
        return WatchedPushOutcome(synced, succeeded)
    }
}
