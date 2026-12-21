package com.nuvio.app.features.trakt

import com.nuvio.app.features.watchprogress.WatchProgressEntry
import com.nuvio.app.features.watchprogress.shouldReplaceProgressSnapshotEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

private const val OPTIMISTIC_PROGRESS_TTL_MS = 3L * 60L * 1000L

class TraktPendingProgress(private val clock: () -> Long) {
    private data class OptimisticProgressEntry(
        val progress: WatchProgressEntry,
        val expiresAtMs: Long,
    )

    private val optimisticProgress = MutableStateFlow<Map<String, OptimisticProgressEntry>>(emptyMap())

    fun clear() { optimisticProgress.value = emptyMap() }

    fun project(entries: List<WatchProgressEntry>): List<WatchProgressEntry> {
        val optimisticEntries = activeOptimisticEntries()
        if (optimisticEntries.isEmpty()) {
            return entries.sortedByDescending { it.lastUpdatedEpochMs }
        }
        return mergeNewestByVideoId(entries + optimisticEntries)
    }

    private fun activeOptimisticEntries(
        now: Long = clock(),
    ): List<WatchProgressEntry> {
        val current = optimisticProgress.value
        if (current.isEmpty()) return emptyList()
        val active = current.filterValues { entry -> entry.expiresAtMs > now }
        if (active.size != current.size) {
            optimisticProgress.value = active
        }
        return active.values.map { it.progress }
    }

    fun put(entry: WatchProgressEntry) {
        val now = clock()
        optimisticProgress.update { current ->
            val active = current
                .filterValues { optimistic -> optimistic.expiresAtMs > now }
                .toMutableMap()
            val existing = active[entry.videoId]?.progress
            if (existing == null || shouldReplaceProgressSnapshotEntry(existing = existing, candidate = entry)) {
                active[entry.videoId] = OptimisticProgressEntry(
                    progress = entry,
                    expiresAtMs = now + OPTIMISTIC_PROGRESS_TTL_MS,
                )
            }
            active
        }
    }

    fun remove(
        shouldRemove: (WatchProgressEntry) -> Boolean,
    ) {
        optimisticProgress.update { current ->
            current.filterValues { optimistic -> !shouldRemove(optimistic.progress) }
        }
    }

    fun reconcile(remoteEntries: List<WatchProgressEntry>) {
        if (remoteEntries.isEmpty() || optimisticProgress.value.isEmpty()) return
        val remoteByVideoId = remoteEntries.associateBy { it.videoId }
        val now = clock()
        optimisticProgress.update { current ->
            current.filter { (videoId, optimistic) ->
                if (optimistic.expiresAtMs <= now) return@filter false
                val remoteEntry = remoteByVideoId[videoId] ?: return@filter true
                !remoteConfirmsOptimisticEntry(
                    remote = remoteEntry,
                    optimistic = optimistic.progress,
                )
            }
        }
    }

    fun hydrate(hydratedByVideoId: Map<String, WatchProgressEntry>): Boolean {
        var changed = false
        optimisticProgress.update { current ->
            val updated = current.mapValues { (videoId, optimistic) ->
                val hydratedEntry = hydratedByVideoId[videoId] ?: return@mapValues optimistic
                val normalizedHydrated = hydratedEntry.normalizedCompletion()
                if (shouldReplaceEntry(existing = optimistic.progress, candidate = normalizedHydrated)) {
                    optimistic.copy(progress = normalizedHydrated)
                } else {
                    optimistic
                }
            }
            if (updated != current) {
                changed = true
            }
            updated
        }

        return changed
    }
}
