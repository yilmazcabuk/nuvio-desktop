package com.nuvio.app.features.mdblist

import com.nuvio.app.features.tracking.TrackingRefreshIntent
private const val JOURNAL_RETENTION_MS = 30L * 24 * 60 * 60 * 1_000

fun mdbListJournalExpired(serverTimeMs: Long, watermarkMs: Long?): Boolean =
    watermarkMs == null || serverTimeMs - watermarkMs !in 0 until JOURNAL_RETENTION_MS

interface MdbListActivityLog {
    val values: Map<String, String?>

    fun watchedChanged(previous: MdbListActivityLog): Boolean = changed(previous) {
        it.contains("watched") || it == "journal_at"
    }

    fun playbackChanged(previous: MdbListActivityLog): Boolean = changed(previous) { it.contains("paused") }
    fun droppedChanged(previous: MdbListActivityLog): Boolean = changed(previous) { it.contains("dropped") }
    fun ratingsChanged(previous: MdbListActivityLog): Boolean = changed(previous) {
        it == "rated_at" || it == "journal_at"
    }

    private fun changed(previous: MdbListActivityLog, includes: (String) -> Boolean): Boolean =
        (values.keys + previous.values.keys).filter(includes).any { values[it] != previous.values[it] }
}

const val MDBLIST_AUTOMATIC_INTERVAL_MS = 15L * 60 * 1_000
const val MDBLIST_ERROR_RETRY_MS = 60_000L

enum class MdbListRefreshTarget { PROGRESS, LIBRARY }

/** Explicit sync may bypass freshness, but never the provider's retry-after deadline. */
fun shouldRefreshMdbList(
    target: MdbListRefreshTarget,
    intent: TrackingRefreshIntent,
    now: Long,
    retryAt: Long?,
    failed: Boolean,
    attemptedAt: Long?,
    invalidated: Boolean,
    checkedAt: Long?,
): Boolean {
    if (retryAt != null && retryAt > now) return false
    if (intent != TrackingRefreshIntent.AUTOMATIC) return true
    if (failed) {
        if (attemptedAt != null && now - attemptedAt in 0 until MDBLIST_ERROR_RETRY_MS) return false
        if (target == MdbListRefreshTarget.PROGRESS) return true
    }
    return invalidated || checkedAt == null || now - checkedAt !in 0 until MDBLIST_AUTOMATIC_INTERVAL_MS
}
