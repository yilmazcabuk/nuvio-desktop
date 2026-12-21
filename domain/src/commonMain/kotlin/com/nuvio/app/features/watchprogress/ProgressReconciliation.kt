package com.nuvio.app.features.watchprogress

import com.nuvio.app.features.watching.sync.ProgressDeltaEvent
import com.nuvio.app.features.watching.sync.ProgressSyncRecord

fun decideWatchProgressDeltaEvent(
    current: WatchProgressEntry?,
    event: ProgressDeltaEvent,
    isLocalDirty: Boolean,
): WatchProgressDeltaDecision<WatchProgressEntry> = decideProgressDelta(
    current = current,
    operation = event.operation,
    isLocalDirty = isLocalDirty,
    decodeUpsert = {
        if (event.videoId.isBlank()) null else event.toProgressSyncRecord().toWatchProgressEntry(cached = current)
    },
    isFresher = WatchProgressEntry::isFresherThan,
)

private fun ProgressSyncRecord.toWatchProgressEntry(cached: WatchProgressEntry?): WatchProgressEntry =
    WatchProgressEntry(
        contentType = contentType,
        parentMetaId = contentId,
        parentMetaType = cached?.parentMetaType ?: contentType,
        videoId = videoId,
        title = cached?.title?.takeIf { it.isNotBlank() } ?: contentId,
        logo = cached?.logo,
        poster = cached?.poster,
        background = cached?.background,
        seasonNumber = season,
        episodeNumber = episode,
        episodeTitle = cached?.episodeTitle,
        episodeThumbnail = cached?.episodeThumbnail,
        lastPositionMs = position,
        durationMs = duration,
        lastUpdatedEpochMs = lastWatched,
        providerName = cached?.providerName,
        providerAddonId = cached?.providerAddonId,
        lastStreamTitle = cached?.lastStreamTitle,
        lastStreamSubtitle = cached?.lastStreamSubtitle,
        pauseDescription = cached?.pauseDescription,
        lastSourceUrl = cached?.lastSourceUrl,
        isCompleted = isWatchProgressComplete(position, duration, false),
        progressKey = resolvedProgressKey(),
    )

private fun ProgressDeltaEvent.toProgressSyncRecord(): ProgressSyncRecord =
    ProgressSyncRecord(
        progressKey = progressKey,
        contentId = contentId,
        contentType = contentType,
        videoId = videoId,
        season = season,
        episode = episode,
        position = position,
        duration = duration,
        lastWatched = lastWatched,
    )

fun mergeWatchProgressEntriesPreservingUnsynced(
    serverEntries: Collection<ProgressSyncRecord>,
    localEntries: Collection<WatchProgressEntry>,
    dirtyProgressKeys: Set<String>,
): Map<String, WatchProgressEntry> {
    val reconciliation = reconcileLocalProgressKeysWithSnapshot(
        serverEntries = serverEntries,
        localEntries = localEntries,
    )
    val effectiveDirtyKeys = dirtyProgressKeys.mapTo(mutableSetOf()) { key ->
        reconciliation.migratedKeys[key] ?: key
    }
    return mergeReconciledProgress(serverEntries, reconciliation.entries, effectiveDirtyKeys).entries
}

data class ProgressMerge(
    val entries: Map<String, WatchProgressEntry>,
    val acknowledgedKeys: Set<String>,
)

fun mergeReconciledProgress(
    serverEntries: Collection<ProgressSyncRecord>,
    localEntries: Collection<WatchProgressEntry>,
    dirtyProgressKeys: Set<String>,
): ProgressMerge {
    val localByProgressKey = localEntries.newestByProgressKey()
    val merged = linkedMapOf<String, WatchProgressEntry>()
    serverEntries.forEach { record ->
        val progressKey = record.resolvedProgressKey()
        val candidate = record.toWatchProgressEntry(cached = localByProgressKey[progressKey])
        val existing = merged[progressKey]
        if (existing == null || candidate.isFresherThan(existing)) {
            merged[progressKey] = candidate
        }
    }

    val acknowledged = dirtyProgressKeys.filterTo(mutableSetOf()) { key ->
        val local = localByProgressKey[key]
        val remote = merged[key]
        remote != null && (local == null || !local.isFresherThan(remote))
    }
    localByProgressKey.forEach { (key, entry) ->
        if (key in dirtyProgressKeys && key !in acknowledged) merged[key] = entry
    }
    return ProgressMerge(merged, acknowledged)
}

fun latestProgressChanges(events: Collection<ProgressDeltaEvent>): Map<String, ProgressDeltaEvent> {
    val latestEventByProgressKey = linkedMapOf<String, ProgressDeltaEvent>()
    events.sortedBy(ProgressDeltaEvent::eventId).forEach { event ->
        val progressKey = event.resolvedProgressKey()
        if (progressKey.isBlank()) {
            return@forEach
        }
        when (event.operation.lowercase()) {
            "delete" -> {
                latestEventByProgressKey[progressKey] = event
            }
            "upsert" -> {
                if (event.videoId.isNotBlank()) {
                    latestEventByProgressKey[progressKey] = event
                }
            }
            else -> Unit
        }
    }

    return latestEventByProgressKey
}
