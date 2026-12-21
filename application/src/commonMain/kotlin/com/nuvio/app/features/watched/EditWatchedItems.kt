package com.nuvio.app.features.watched

import com.nuvio.app.features.details.MetaDetails
import com.nuvio.app.features.tracking.TrackingProviderId
import com.nuvio.app.features.tracking.WatchProgressSource
import com.nuvio.app.features.tracking.providerId

class EditWatchedItems(
    private val itemsStore: WatchedItemsStore,
    private val sourceForEdit: () -> WatchProgressSource,
    private val providerExtraWatchedKeys: MutableMap<TrackingProviderId, Set<String>>,
    private val nowMs: () -> Long,
    private val restoreNextUp: (String) -> Unit,
    private val hasListeners: () -> Boolean,
    private val emit: (List<WatchedItem>, Boolean) -> Unit,
    private val changed: () -> Unit,
    private val pushMarks: (Collection<WatchedItem>, WatchedTrackerHistorySync, WatchProgressSource) -> Unit,
    private val pushDeletion: (Collection<WatchedItem>, WatchProgressSource) -> Unit,
) {
    fun toggleWatched(item: WatchedItem) {
        val isMarked = isWatched(
            id = item.id,
            type = item.type,
            season = item.season,
            episode = item.episode,
        )
        if (isMarked) {
            unmarkWatched(item)
        } else {
            markWatched(item)
        }
    }

    fun markWatched(item: WatchedItem) {
        markWatched(listOf(item))
    }

    fun markWatched(items: Collection<WatchedItem>) {
        items.filter { it.isEpisode }.map { it.id }.distinct().forEach {
            restoreNextUp(it)
        }
        val changedItems = if (hasListeners()) {
            items.filterNot { isWatched(it.id, it.type, it.season, it.episode) }
        } else {
            emptyList()
        }
        markWatched(items = items, trackerHistorySync = WatchedTrackerHistorySync.Mirror)
        emit(changedItems, true)
    }

    fun markWatchedFromPlaybackCompletion(item: WatchedItem, syncRemote: Boolean = true) {
        markWatched(
            items = listOf(item),
            trackerHistorySync = WatchedTrackerHistorySync.Skip,
            syncRemote = syncRemote,
        )
    }

    fun markWatchedLocally(items: Collection<WatchedItem>) {
        markWatched(items = items, trackerHistorySync = WatchedTrackerHistorySync.Skip, syncRemote = false)
    }

    fun unmarkWatchedLocally(items: Collection<WatchedItem>) {
        unmarkWatched(items = items, syncRemote = false)
    }

    private fun markWatched(
        items: Collection<WatchedItem>,
        trackerHistorySync: WatchedTrackerHistorySync,
        syncRemote: Boolean = true,
    ) {
        if (items.isEmpty()) return
        val source = sourceForEdit()
        val markedAt = nowMs()
        val timestampedItems = items.map { watchedItem ->
            watchedItem.copy(markedAtEpochMs = markedAt)
        }
        itemsStore.update { nuvioItems, providerItems, dirtyNuvioKeys, dirtyProviderKeys ->
            val targetItems = source.providerId
                ?.let { providerId -> providerItems.getOrPut(providerId, ::mutableMapOf) }
                ?: nuvioItems
            val dirtyKeys = source.providerId
                ?.let { providerId -> dirtyProviderKeys.getOrPut(providerId, ::mutableSetOf) }
                ?: dirtyNuvioKeys
            timestampedItems.forEach { watchedItem ->
                val key = watchedItemKey(watchedItem.type, watchedItem.id, watchedItem.season, watchedItem.episode)
                targetItems[key] = watchedItem
                dirtyKeys += key
            }
        }
        changed()
        if (syncRemote) pushMarks(timestampedItems, trackerHistorySync, source)
    }

    fun unmarkWatched(item: WatchedItem) {
        unmarkWatched(listOf(item))
    }

    fun unmarkWatched(
        id: String,
        type: String,
        season: Int? = null,
        episode: Int? = null,
    ) {
        unmarkWatched(
            listOf(
                WatchedItem(
                    id = id,
                    type = type,
                    name = "",
                    season = season,
                    episode = episode,
                    markedAtEpochMs = 0L,
                ),
            ),
        )
    }

    fun unmarkWatched(items: Collection<WatchedItem>) {
        val changedItems = if (hasListeners()) {
            items.filter { isWatched(it.id, it.type, it.season, it.episode) }
        } else {
            emptyList()
        }
        unmarkWatched(items = items, syncRemote = true)
        emit(changedItems, false)
    }

    private fun unmarkWatched(items: Collection<WatchedItem>, syncRemote: Boolean) {
        if (items.isEmpty()) return
        val source = sourceForEdit()
        val (removedItems, removedExtraKeys) = itemsStore.update { nuvioItems, providerItems, dirtyNuvioKeys, dirtyProviderKeys ->
            val targetItems = source.providerId
                ?.let { providerId -> providerItems.getOrPut(providerId, ::mutableMapOf) }
                ?: nuvioItems
            val dirtyKeys = source.providerId
                ?.let { providerId -> dirtyProviderKeys.getOrPut(providerId, ::mutableSetOf) }
                ?: dirtyNuvioKeys
            var extraKeysChanged = false
            val removed = items.mapNotNull { watchedItem ->
                val keys = watchedItemKeys(
                    type = watchedItem.type,
                    id = watchedItem.id,
                    season = watchedItem.season,
                    episode = watchedItem.episode,
                )
                val matchingKey = keys.firstOrNull(targetItems::containsKey)
                source.providerId?.let { providerId ->
                    providerExtraWatchedKeys[providerId]?.let { extraKeys ->
                        val updated = extraKeys - keys
                        if (updated != extraKeys) {
                            providerExtraWatchedKeys[providerId] = updated
                            extraKeysChanged = true
                        }
                    }
                }
                matchingKey?.let(targetItems::remove)?.let { storeItem ->
                    if (watchedItem.videoId != null && storeItem.videoId == null) {
                        storeItem.copy(videoId = watchedItem.videoId)
                    } else {
                        storeItem
                    }
                }?.also { dirtyKeys.remove(matchingKey) }
            }
            removed to extraKeysChanged
        }
        if (removedItems.isNotEmpty() || removedExtraKeys) changed()
        if (!syncRemote) return
        if (removedItems.isNotEmpty()) {
            pushDeletion(removedItems, source)
        } else if (source.providerId != null) {
            pushDeletion(items.toList(), source)
        }
    }

    fun isWatched(
        id: String,
        type: String,
        season: Int? = null,
        episode: Int? = null,
    ): Boolean {
        val source = sourceForEdit()
        val keys = watchedItemKeys(type = type, id = id, season = season, episode = episode)
        val stored = itemsStore.read { nuvioItems, providerItems, _, _ ->
            source.providerId?.let { providerId ->
                providerItems[providerId]?.let { itemsByKey -> keys.any(itemsByKey::containsKey) } == true
            } ?: keys.any(nuvioItems::containsKey)
        }
        if (stored) return true
        val providerId = source.providerId ?: return false
        return providerExtraWatchedKeys[providerId]?.let { extraKeys -> keys.any(extraKeys::contains) } == true
    }

    fun reconcileSeries(meta: MetaDetails, completed: Boolean) {
        val marked = isWatched(meta.id, meta.type)
        if (marked == completed) return
        val series = listOf(meta.toSeriesWatchedItem())
        if (completed) {
            markWatched(series, WatchedTrackerHistorySync.Mirror)
        } else {
            unmarkWatched(series, syncRemote = true)
        }
    }
}
