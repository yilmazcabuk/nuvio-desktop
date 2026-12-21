package com.nuvio.app.features.simkl

internal class SimklSyncEngine(
    remote: SimklSyncRemote,
    nowEpochMs: () -> Long,
) {
    private val sync = SynchronizeSimkl(
        source = SimklCatalogAdapter(remote),
        catalog = SimklCatalogEntries(SimklLibraryEntry::stableKey, simklEntryComparator),
        now = nowEpochMs,
        reconcile = { state -> state.toSnapshot().reconcileWatchedPlayback().toState() },
    )

    suspend fun synchronize(current: SimklSyncSnapshot): SimklSyncSnapshot =
        sync.synchronize(current.toState()).toSnapshot()
}

private class SimklCatalogAdapter(private val remote: SimklSyncRemote) :
    SimklCatalogSource<SimklLibraryEntry, SimklPlaybackSession, SimklActivities> {
    override suspend fun activities() = remote.fetchActivities()
    override fun watermark(activities: SimklActivities) = activities.all

    override fun versions(activities: SimklActivities): SimklCatalogVersions {
        val domains = SimklMediaType.entries.map(activities::domain)
        return SimklCatalogVersions(
            items = domains.flatMap { listOf(it.ratedAt, it.plantowatch, it.watching, it.completed, it.hold, it.dropped) },
            removals = domains.map { it.removedFromList },
            playback = domains.map { it.playback },
        )
    }

    override suspend fun initialEntries() = SimklMediaType.entries.flatMap { type ->
        remote.fetchAllItems(SimklAllItemsRequest.Bootstrap(type)).entriesFor(type)
    }

    override suspend fun changes(since: String): List<SimklLibraryEntry> {
        val delta = remote.fetchAllItems(SimklAllItemsRequest.Changes(since))
        return delta.presentTypes().flatMap(delta::entriesFor)
    }

    override suspend fun currentIds(): List<SimklLibraryEntry> {
        val response = remote.fetchAllItems(SimklAllItemsRequest.CurrentIds)
        return SimklMediaType.entries.flatMap(response::entriesFor)
    }

    override suspend fun playback() = remote.fetchPlayback()
    override fun mergePlayback(fetched: List<SimklPlaybackSession>, held: List<SimklPlaybackSession>) =
        mergeFetchedPlayback(fetched = fetched, held = held)
}

private fun SimklSyncSnapshot.toState() = SimklCatalogState(
    isInitialized, watermark, activities, entries, playback, lastSyncedAtEpochMs, lastCheckedAtEpochMs, schemaVersion,
)

private fun SimklCatalogState<SimklLibraryEntry, SimklPlaybackSession, SimklActivities>.toSnapshot() =
    SimklSyncSnapshot(
        schemaVersion = schemaVersion,
        isInitialized = initialized,
        watermark = watermark,
        activities = activities,
        entries = entries,
        playback = playback,
        lastSyncedAtEpochMs = syncedAt,
        lastCheckedAtEpochMs = checkedAt,
    )

private val simklEntryComparator = compareBy<SimklLibraryEntry>(
    { entry -> entry.mediaType.ordinal },
    { entry -> entry.media?.title.orEmpty().lowercase() },
    { entry -> entry.stableKey().orEmpty() },
)
