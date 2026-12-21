package com.nuvio.app.features.simkl

sealed interface SimklAllItemsRequest {
    val type: SimklMediaType?

    data class Bootstrap(
        override val type: SimklMediaType,
    ) : SimklAllItemsRequest

    data class Changes(
        val dateFrom: String,
    ) : SimklAllItemsRequest {
        override val type: SimklMediaType? = null
    }

    data object CurrentIds : SimklAllItemsRequest {
        override val type: SimklMediaType? = null
    }
}

interface SimklSyncRemote {
    suspend fun fetchActivities(): SimklActivities
    suspend fun fetchAllItems(request: SimklAllItemsRequest): SimklAllItemsResponse
    suspend fun fetchPlayback(): List<SimklPlaybackSession>
}

class SimklSyncEngine(
    private val remote: SimklSyncRemote,
    private val preference: () -> SimklAnimeIdPreference = { DEFAULT_SIMKL_ANIME_ID_PREFERENCE },
    private val nowEpochMs: () -> Long,
) {
    suspend fun synchronize(current: SimklSyncSnapshot): SimklSyncSnapshot {
        if (!current.isInitialized) return initialSync()

        val activities = remote.fetchActivities()
        if (activities.all == current.watermark) {
            return current.copy(
                activities = activities,
                lastCheckedAtEpochMs = nowEpochMs(),
            )
        }
        val watermark = current.watermark ?: return initialSync()

        var entries = current.entries
        if (hasAllItemsActivityChanged(current.activities, activities)) {
            val delta = remote.fetchAllItems(SimklAllItemsRequest.Changes(watermark))
            entries = mergeDelta(entries, delta)
        }

        if (hasRemovalActivityChanged(current.activities, activities)) {
            val authoritativeIds = remote.fetchAllItems(SimklAllItemsRequest.CurrentIds)
            entries = reconcileRemovedEntries(entries, authoritativeIds)
        }

        val playback = if (hasPlaybackActivityChanged(current.activities, activities)) {
            mergeFetchedPlayback(fetched = remote.fetchPlayback(), held = current.playback)
        } else {
            current.playback
        }

        val now = nowEpochMs()
        return current.copy(
            watermark = activities.all,
            activities = activities,
            entries = entries,
            playback = playback,
            lastSyncedAtEpochMs = now,
            lastCheckedAtEpochMs = now,
        ).reconcileWatchedPlayback(preference())
    }

    private suspend fun initialSync(): SimklSyncSnapshot {
        val entries = buildList {
            SimklMediaType.entries.forEach { type ->
                addAll(
                    remote.fetchAllItems(SimklAllItemsRequest.Bootstrap(type))
                        .entriesFor(type),
                )
            }
        }
        val playback = remote.fetchPlayback()
        val activities = remote.fetchActivities()
        val now = nowEpochMs()
        return SimklSyncSnapshot(
            isInitialized = true,
            watermark = activities.all,
            activities = activities,
            entries = entries.distinctBy(SimklLibraryEntry::stableKey),
            playback = playback,
            lastSyncedAtEpochMs = now,
            lastCheckedAtEpochMs = now,
        ).reconcileWatchedPlayback(preference())
    }
}
