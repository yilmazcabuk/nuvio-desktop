package com.nuvio.app.features.watchprogress

import com.nuvio.app.features.watching.domain.DefaultContinueWatchingLimit
import com.nuvio.app.features.watching.domain.WatchingContentRef
import com.nuvio.app.features.watching.domain.WatchingProgressRecord
import com.nuvio.app.features.watching.domain.continueWatchingProgressEntries
import com.nuvio.app.features.watching.domain.isMalformedNextUpSeedContentId
import com.nuvio.app.features.watching.domain.isProgressComplete
import com.nuvio.app.features.watching.domain.isSeriesLikeWatchingContentType
import com.nuvio.app.features.watching.domain.resumeProgressForSeries
import com.nuvio.app.features.watching.domain.shouldStoreProgress

const val ContinueWatchingLimit = DefaultContinueWatchingLimit

fun shouldStoreWatchProgress(
    positionMs: Long,
    durationMs: Long,
): Boolean = shouldStoreProgress(positionMs = positionMs, durationMs = durationMs)

fun isWatchProgressComplete(
    positionMs: Long,
    durationMs: Long,
    isEnded: Boolean,
): Boolean = isProgressComplete(
    positionMs = positionMs,
    durationMs = durationMs,
    isEnded = isEnded,
)

fun List<WatchProgressEntry>.resumeEntryForSeries(metaId: String): WatchProgressEntry? {
    val candidates = newestByProgressKey().values.toList()
    val normalizedMetaId = metaId.trim()
    if (normalizedMetaId.isEmpty()) return null
    val contentCandidates = candidates.filter { entry ->
        entry.parentMetaId.trim() == normalizedMetaId
    }
    val seed = contentCandidates.firstOrNull() ?: return null
    val hasSeriesCandidate = contentCandidates.any { entry ->
        entry.parentMetaType.isSeriesLikeWatchingContentType()
    }
    val requestedType = if (hasSeriesCandidate) "series" else seed.parentMetaType

    return resumeProgressForSeries(
        content = WatchingContentRef(type = requestedType, id = normalizedMetaId),
        progressRecords = candidates.map(WatchProgressEntry::toDomainProgressRecord),
    )?.let { record ->
        candidates.firstOrNull { entry -> entry.resolvedProgressKey() == record.identityKey }
    }
}

fun List<WatchProgressEntry>.continueWatchingEntries(
    limit: Int = ContinueWatchingLimit,
): List<WatchProgressEntry> {
    val selectionEntries = filter { entry ->
        entry.isEffectivelyCompleted || entry.shouldTreatAsInProgressForContinueWatching()
    }.newestByProgressKey().values.toList()
    val domainEntries = continueWatchingProgressEntries(
        progressRecords = selectionEntries.map(WatchProgressEntry::toDomainProgressRecord),
        limit = limit,
    )
    val identityKeys = domainEntries.map { record -> record.identityKey }.toSet()
    return selectionEntries
        .filter { entry -> entry.resolvedProgressKey() in identityKeys }
        .filter { entry -> entry.shouldTreatAsInProgressForContinueWatching() }
        .sortedByDescending { it.lastUpdatedEpochMs }
}

fun WatchProgressEntry.shouldTreatAsInProgressForContinueWatching(): Boolean =
    isInProgress(historyOnly = source == WatchProgressSourceTraktHistory || source == WatchProgressSourceTraktShowProgress)

fun WatchProgressEntry.shouldUseAsCompletedSeedForContinueWatching(): Boolean {
    val entry = normalizedCompletion()
    if (isMalformedNextUpSeedContentId(entry.parentMetaId)) return false
    return entry.isEffectivelyCompleted
}

fun shouldReplaceProgressSnapshotEntry(
    existing: WatchProgressEntry,
    candidate: WatchProgressEntry,
): Boolean = shouldReplaceProgressSnapshot(
    existing = ProgressSnapshot(existing.lastUpdatedEpochMs, existing.shouldTreatAsInProgressForContinueWatching()),
    candidate = ProgressSnapshot(candidate.lastUpdatedEpochMs, candidate.shouldTreatAsInProgressForContinueWatching()),
)

fun shouldCascadeCompletedProgressToWatchedHistory(
    entry: WatchProgressEntry,
    providerOwnsCompletedHistory: Boolean,
): Boolean = !providerOwnsCompletedHistory && entry.normalizedCompletion().isCompleted

private fun WatchProgressEntry.toDomainProgressRecord(): WatchingProgressRecord =
    normalizedCompletion().let { entry ->
        WatchingProgressRecord(
            content = WatchingContentRef(
                type = entry.parentMetaType,
                id = entry.parentMetaId,
            ),
            videoId = entry.videoId,
            seasonNumber = entry.seasonNumber,
            episodeNumber = entry.episodeNumber,
            lastUpdatedEpochMs = entry.lastUpdatedEpochMs,
            lastPositionMs = entry.lastPositionMs,
            isCompleted = entry.isEffectivelyCompleted,
            episodeTitle = entry.episodeTitle,
            episodeThumbnail = entry.episodeThumbnail,
            identityKey = entry.resolvedProgressKey(),
        )
    }
