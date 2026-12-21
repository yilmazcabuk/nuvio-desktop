package com.nuvio.app.features.watchprogress

import com.nuvio.app.features.tracking.TrackingProgressProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

class EditProgress(
    private val local: LocalProgress,
    private val provider: () -> TrackingProgressProvider?,
    private val currentEntries: () -> List<WatchProgressEntry>,
    private val scope: CoroutineScope,
    private val removeProviderProgress: suspend (TrackingProgressProvider, Collection<WatchProgressEntry>, String) -> Unit,
    private val pushDeleteToServer: (Collection<WatchProgressEntry>) -> Unit,
    private val publish: () -> Unit,
    private val persist: () -> Unit,
) {
    fun applyExternalProgress(entries: List<WatchProgressEntry>) {
        var changed = false
        entries.forEach { candidate ->
            val entry = local.localEntriesSnapshot().resolveIdentityForUpsert(candidate)
            val existing = local.localEntry(entry.resolvedProgressKey())
            if (existing != null && existing.lastUpdatedEpochMs >= entry.lastUpdatedEpochMs) return@forEach
            local.upsertLocalEntry(entry)
            changed = true
        }
        if (changed) {
            publish()
            persist()
        }
    }

    fun clearProgress(
        videoIds: Collection<String>,
        parentMetaId: String? = null,
    ) {
        if (videoIds.isEmpty()) return

        provider()?.let { provider ->
            val entriesToRemove = currentEntries().filter { entry ->
                entry.videoId in videoIds &&
                    (parentMetaId == null || entry.parentMetaId == parentMetaId)
            }
            val locallyRemovedEntries = local.removeStoredLocalEntries(entriesToRemove)
            provider.applyOptimisticRemoval(entriesToRemove)
            if (locallyRemovedEntries.isNotEmpty()) persist()
            publish()
            if (entriesToRemove.isNotEmpty()) {
                scope.launch {
                    removeProviderProgress(provider, entriesToRemove, "clear playback progress")
                }
            }
            return
        }

        val removedEntries = local.removeLocalEntriesForVideoIds(
            videoIds = videoIds,
            parentMetaId = parentMetaId,
        )
        if (removedEntries.isNotEmpty()) {
            publish()
            persist()
            pushDeleteToServer(removedEntries)
        }
    }

    fun removeProgress(
        contentId: String,
        seasonNumber: Int? = null,
        episodeNumber: Int? = null,
    ) {
        val normalizedContentId = contentId.trim()
        if (normalizedContentId.isBlank()) return

        val entriesToRemove = currentEntries().filter { entry ->
            if (entry.parentMetaId != normalizedContentId) {
                false
            } else if (seasonNumber != null && episodeNumber != null) {
                entry.seasonNumber == seasonNumber && entry.episodeNumber == episodeNumber
            } else {
                true
            }
        }
        if (entriesToRemove.isEmpty()) return

        provider()?.let { provider ->
            val locallyRemovedEntries = local.removeStoredLocalEntries(entriesToRemove)
            provider.applyOptimisticRemoval(entriesToRemove)
            if (locallyRemovedEntries.isNotEmpty()) persist()
            publish()
            scope.launch {
                removeProviderProgress(provider, entriesToRemove, "remove playback progress")
            }
            return
        }

        entriesToRemove.forEach { entry ->
            local.removeLocalEntry(entry.resolvedProgressKey())
        }
        publish()
        persist()
        pushDeleteToServer(entriesToRemove)
    }
}
