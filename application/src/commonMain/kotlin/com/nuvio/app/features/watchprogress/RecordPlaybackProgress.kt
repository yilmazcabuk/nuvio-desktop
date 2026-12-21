package com.nuvio.app.features.watchprogress

import com.nuvio.app.features.player.PlayerPlaybackSnapshot
import com.nuvio.app.features.tracking.TrackingProgressProvider

class RecordPlaybackProgress(
    private val provider: () -> TrackingProgressProvider?,
    private val nowMs: () -> Long,
    private val isActive: (Int) -> Boolean,
    private val currentEntries: () -> List<WatchProgressEntry>,
    private val storedIdentity: (Int, WatchProgressEntry) -> WatchProgressEntry,
    private val saveStored: (Int, WatchProgressEntry) -> WatchProgressEntry,
    private val remoteWrites: RemoteProgressWriteDeduplicator,
    private val restoreNextUp: (String) -> Unit,
    private val clear: (String, String) -> Unit,
    private val updateLocal: (WatchProgressEntry) -> Unit,
    private val publishAndPersist: () -> Unit,
    private val enrichIfNeeded: (WatchProgressEntry) -> Unit,
    private val push: (WatchProgressEntry, Int) -> Unit,
    private val recordHistory: (WatchProgressEntry, Boolean) -> Unit,
) {
    fun record(session: WatchProgressPlaybackSession, snapshot: PlayerPlaybackSnapshot, syncRemote: Boolean) {
        val profile = session.profileId
        val tracker = provider()
        val parent = tracker?.normalizeParentContentId(session.parentMetaId, session.videoId) ?: session.parentMetaId
        val candidate = session.progressAt(snapshot, parent, nowMs()) ?: return
        val active = isActive(profile)
        val entry = if (active) currentEntries().resolveIdentityForUpsert(candidate) else storedIdentity(profile, candidate)
        if (syncRemote && !remoteWrites.shouldSend(profile, entry, candidate.lastUpdatedEpochMs)) return

        // An external player can report back after a profile change.
        if (!active) {
            val saved = saveStored(profile, entry)
            if (syncRemote) push(saved, profile)
            return
        }
        if (entry.parentMetaType.equals("series", ignoreCase = true)) restoreNextUp(entry.parentMetaId)
        if (syncRemote && tracker == null && entry.isCompleted && entry.durationMs <= 0L) {
            // A completion without a duration has no progress to sync.
            clear(entry.videoId, entry.parentMetaId)
            recordHistory(entry, true)
            return
        }

        updateLocal(entry)
        tracker?.applyOptimisticProgress(entry)
        publishAndPersist()
        enrichIfNeeded(entry)
        if (syncRemote) push(entry, profile)
        if (shouldCascadeCompletedProgressToWatchedHistory(entry, tracker?.ownsCompletedHistoryProjection == true)) {
            recordHistory(entry, syncRemote)
        }
    }
}
