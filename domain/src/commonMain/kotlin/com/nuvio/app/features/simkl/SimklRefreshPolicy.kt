package com.nuvio.app.features.simkl

import com.nuvio.app.features.tracking.TrackingRefreshIntent

const val SIMKL_AUTOMATIC_REFRESH_INTERVAL_MINUTES = 15
const val SIMKL_AUTOMATIC_REFRESH_INTERVAL_MS =
    SIMKL_AUTOMATIC_REFRESH_INTERVAL_MINUTES * 60L * 1_000L
val simklConnectionRefreshIntent = TrackingRefreshIntent.AUTOMATIC
val simklProgressRefreshIntent = TrackingRefreshIntent.AUTOMATIC

fun shouldRunSimklRefresh(
    intent: TrackingRefreshIntent,
    lastCheckedAtEpochMs: Long?,
    nowEpochMs: Long,
    hasError: Boolean,
    automaticIntervalMs: Long = SIMKL_AUTOMATIC_REFRESH_INTERVAL_MS,
): Boolean {
    if (intent != TrackingRefreshIntent.AUTOMATIC) return true
    if (hasError || lastCheckedAtEpochMs == null) return true

    val elapsedMs = nowEpochMs - lastCheckedAtEpochMs
    return elapsedMs < 0L || elapsedMs >= automaticIntervalMs
}
