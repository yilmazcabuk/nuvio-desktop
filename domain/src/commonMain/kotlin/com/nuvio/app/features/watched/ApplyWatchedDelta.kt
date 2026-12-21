package com.nuvio.app.features.watched

import com.nuvio.app.core.media.isEpisodicType
import com.nuvio.app.features.watching.sync.WatchedDeltaEvent

data class WatchedDeltaSummary(
    val upsertCount: Int,
    val deleteCount: Int,
    val removedCount: Int,
    val removedByFallbackKeyCount: Int,
    val preservedDirtyCount: Int,
    val acknowledgedDirtyCount: Int,
    val ignoredCount: Int,
)

fun applyWatchedDeltaEvents(
    targetItems: MutableMap<String, WatchedItem>,
    dirtyKeys: MutableSet<String>,
    events: Collection<WatchedDeltaEvent>,
): WatchedDeltaSummary {
    var upsertCount = 0
    var deleteCount = 0
    var removedCount = 0
    var removedByFallbackKeyCount = 0
    var preservedDirtyCount = 0
    var acknowledgedDirtyCount = 0
    var ignoredCount = 0

    events.forEach { event ->
        val key = watchedItemKey(event.contentType, event.contentId, event.season, event.episode)
        when (event.operation.lowercase()) {
            "upsert" -> {
                upsertCount += 1
                val remoteItem = WatchedItem(
                    id = event.contentId,
                    type = event.contentType,
                    name = event.title,
                    season = event.season,
                    episode = event.episode,
                    markedAtEpochMs = normalizeWatchedMarkedAtEpochMs(event.watchedAt),
                )
                val localItem = targetItems[key]?.normalizedMarkedAt()
                if (
                    key in dirtyKeys &&
                    localItem != null &&
                    remoteItem.markedAtEpochMs < localItem.markedAtEpochMs
                ) {
                    preservedDirtyCount += 1
                } else {
                    targetItems[key] = remoteItem
                    if (dirtyKeys.remove(key)) {
                        acknowledgedDirtyCount += 1
                    }
                }
            }
            "delete" -> {
                deleteCount += 1
                val matchingKey = if (key in targetItems) {
                    key
                } else {
                    findWatchedItemStableDeleteKey(
                        targetItems = targetItems,
                        contentId = event.contentId,
                        contentType = event.contentType,
                        season = event.season,
                        episode = event.episode,
                    )
                }
                if (matchingKey == null) {
                    return@forEach
                }
                if (matchingKey in dirtyKeys) {
                    preservedDirtyCount += 1
                    return@forEach
                }
                val removedItem = targetItems.remove(matchingKey)
                if (removedItem != null) {
                    removedCount += 1
                    if (matchingKey != key) {
                        removedByFallbackKeyCount += 1
                    }
                }
            }
            else -> {
                ignoredCount += 1
            }
        }
    }

    return WatchedDeltaSummary(
        upsertCount = upsertCount,
        deleteCount = deleteCount,
        removedCount = removedCount,
        removedByFallbackKeyCount = removedByFallbackKeyCount,
        preservedDirtyCount = preservedDirtyCount,
        acknowledgedDirtyCount = acknowledgedDirtyCount,
        ignoredCount = ignoredCount,
    )
}

private fun findWatchedItemStableDeleteKey(
    targetItems: Map<String, WatchedItem>,
    contentId: String,
    contentType: String,
    season: Int?,
    episode: Int?,
): String? = targetItems.entries.firstOrNull { (_, item) ->
    item.id == contentId &&
        watchedDeleteTypesCompatible(remoteType = contentType, localType = item.type) &&
        item.season == season &&
        item.episode == episode
}?.key

private fun watchedDeleteTypesCompatible(remoteType: String, localType: String): Boolean {
    if (remoteType.equals(localType, ignoreCase = true)) return true
    return remoteType.isEpisodicType() && localType.isEpisodicType()
}
