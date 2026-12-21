package com.nuvio.app.features.trakt

import com.nuvio.app.features.watchprogress.WatchProgressEntry
import com.nuvio.app.features.watchprogress.shouldReplaceProgressSnapshotEntry
import kotlin.math.abs

fun remoteConfirmsOptimisticEntry(
    remote: WatchProgressEntry,
    optimistic: WatchProgressEntry,
): Boolean {
    val normalizedRemote = remote.normalizedCompletion()
    val normalizedOptimistic = optimistic.normalizedCompletion()
    val remoteNewEnough = normalizedRemote.lastUpdatedEpochMs >= normalizedOptimistic.lastUpdatedEpochMs - 60_000L
    if (normalizedOptimistic.isEffectivelyCompleted) {
        return normalizedRemote.isEffectivelyCompleted && remoteNewEnough
    }

    val closeEnough = abs(normalizedRemote.progressFraction - normalizedOptimistic.progressFraction) <= 0.03f
    return closeEnough && remoteNewEnough
}

fun mergeNewestByVideoId(entries: List<WatchProgressEntry>): List<WatchProgressEntry> {
    val mergedByVideoId = linkedMapOf<String, WatchProgressEntry>()
    entries.forEach { rawEntry ->
        val entry = rawEntry.normalizedCompletion()
        val existing = mergedByVideoId[entry.videoId]
        if (existing == null || shouldReplaceProgressSnapshotEntry(existing = existing, candidate = entry)) {
            mergedByVideoId[entry.videoId] = entry
        }
    }

    return mergedByVideoId.values
        .toList()
        .sortedByDescending { it.lastUpdatedEpochMs }
}

fun mergeEntriesPreferRichMetadata(
    current: List<WatchProgressEntry>,
    hydrated: List<WatchProgressEntry>,
): List<WatchProgressEntry> {
    val merged = current.associateBy { it.videoId }.toMutableMap()
    hydrated.forEach { candidate ->
        val existing = merged[candidate.videoId]
        if (existing == null || shouldReplaceEntry(existing = existing, candidate = candidate)) {
            merged[candidate.videoId] = candidate
        }
    }
    return merged.values.toList()
}

fun shouldReplaceEntry(existing: WatchProgressEntry, candidate: WatchProgressEntry): Boolean {
    if (candidate.lastUpdatedEpochMs != existing.lastUpdatedEpochMs) {
        return candidate.lastUpdatedEpochMs > existing.lastUpdatedEpochMs
    }
    return metadataScore(candidate) > metadataScore(existing)
}

private fun metadataScore(entry: WatchProgressEntry): Int {
    var score = 0
    if (!entry.logo.isNullOrBlank()) score += 1
    if (!entry.poster.isNullOrBlank()) score += 1
    if (!entry.background.isNullOrBlank()) score += 1
    if (!entry.episodeTitle.isNullOrBlank()) score += 1
    if (!entry.episodeThumbnail.isNullOrBlank()) score += 1
    if (!entry.pauseDescription.isNullOrBlank()) score += 1
    return score
}

fun normalizeTraktProgressPercent(rawProgress: Float?): Float? {
    val value = rawProgress ?: return null
    if (!value.isFinite()) return null
    val normalized = when {
        value <= 1f -> value * 100f
        else -> value
    }
    return normalized.coerceIn(0f, 100f)
}

fun hasCompleteTraktEpisodeContext(
    seasonNumber: Int?,
    episodeNumber: Int?,
): Boolean = (seasonNumber == null) == (episodeNumber == null)

fun WatchProgressEntry.matchesTraktRemovalContext(
    contentId: String,
    seasonNumber: Int? = null,
    episodeNumber: Int? = null,
): Boolean {
    val normalizedContentId = contentId.trim()
    if (normalizedContentId.isBlank()) return false
    if (!hasCompleteTraktEpisodeContext(seasonNumber, episodeNumber)) return false
    if (parentMetaId != normalizedContentId) return false
    return seasonNumber == null || (
        this.seasonNumber == seasonNumber && this.episodeNumber == episodeNumber
    )
}

fun traktWatchCutoff(days: Int, nowEpochMs: Long): Long? {
    val cap = normalizeTraktContinueWatchingDaysCap(days)
    return if (cap == TRAKT_CONTINUE_WATCHING_DAYS_CAP_ALL) null else nowEpochMs - cap * 86_400_000L
}
