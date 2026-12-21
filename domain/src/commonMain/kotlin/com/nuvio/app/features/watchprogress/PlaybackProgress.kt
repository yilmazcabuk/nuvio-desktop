package com.nuvio.app.features.watchprogress

import com.nuvio.app.features.watching.domain.isProgressComplete

const val WatchProgressCompletionPercentThreshold = 90f
private const val WatchProgressSnapshotConflictToleranceMs = 1_000L

data class PlaybackProgress(
    val lastPositionMs: Long,
    val durationMs: Long,
    val progressPercent: Float?,
    val isCompleted: Boolean,
) {
    val normalizedProgressPercent: Float?
        get() = progressPercent?.coerceIn(0f, 100f)

    val isEffectivelyCompleted: Boolean
        get() = isCompleted ||
            (normalizedProgressPercent?.let { it >= WatchProgressCompletionPercentThreshold } == true) ||
            (durationMs > 0L && isProgressComplete(lastPositionMs, durationMs, false))

    val progressFraction: Float
        get() {
            normalizedProgressPercent?.let { explicitPercent ->
                return (explicitPercent / 100f).coerceIn(0f, 1f)
            }
            return if (durationMs > 0L) {
                (lastPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
        }

    fun normalizedCompletion(): PlaybackProgress {
        val completed = isEffectivelyCompleted
        // Preserve the upstream position. Completion is a state derived at the
        // 90% threshold, not evidence that playback reached the exact duration.
        // Rewriting it to duration made a pulled 94% row oscillate between 94%
        // and 100% across reloads.
        val normalizedPositionMs = lastPositionMs.coerceAtLeast(0L)
        val normalizedPercent = when {
            normalizedProgressPercent != null -> normalizedProgressPercent
            completed && durationMs <= 0L -> 100f
            else -> null
        }

        return if (
            completed == isCompleted &&
            normalizedPositionMs == lastPositionMs &&
            normalizedPercent == progressPercent
        ) {
            this
        } else {
            copy(
                lastPositionMs = normalizedPositionMs,
                isCompleted = completed,
                progressPercent = normalizedPercent,
            )
        }
    }

    fun resolveResumePosition(actualDurationMs: Long): Long {
        if (actualDurationMs <= 0L) return lastPositionMs.coerceAtLeast(0L)
        if (durationMs > 0L && lastPositionMs > 0L) {
            return lastPositionMs.coerceIn(0L, actualDurationMs)
        }
        normalizedProgressPercent?.let { percent ->
            val fraction = (percent / 100f).coerceIn(0f, 1f)
            return (actualDurationMs * fraction).toLong()
        }
        return lastPositionMs.coerceAtLeast(0L)
    }

    fun isInProgress(historyOnly: Boolean): Boolean =
        !historyOnly && !isEffectivelyCompleted &&
            (lastPositionMs > 0L || normalizedProgressPercent?.let { it > 0f } == true)
}

data class ProgressSnapshot(val lastUpdatedEpochMs: Long, val inProgress: Boolean)

fun shouldReplaceProgressSnapshot(existing: ProgressSnapshot, candidate: ProgressSnapshot): Boolean {
    if (existing.inProgress == candidate.inProgress) {
        return candidate.lastUpdatedEpochMs > existing.lastUpdatedEpochMs
    }
    // A nearly simultaneous completion can belong to the previous viewing.
    val resumed = if (candidate.inProgress) candidate else existing
    val other = if (candidate.inProgress) existing else candidate
    val keepResume = resumed.lastUpdatedEpochMs >= other.lastUpdatedEpochMs - WatchProgressSnapshotConflictToleranceMs
    return candidate.inProgress == keepResume
}
