package com.nuvio.app.features.player

import com.nuvio.app.features.details.MetaVideo
import com.nuvio.app.features.streams.StreamItem

internal const val PlaybackProgressPersistIntervalMs = 60_000L
internal const val PlayerDoubleTapSeekStepMs = 10_000L
internal const val PlayerDoubleTapSeekResetDelayMs = 800L
internal const val PlayerLockedOverlayDurationMs = 2_000L
internal const val PlayerSeekProgressSyncDebounceMs = 700L

internal enum class PlayerSeekDirection {
    Backward,
    Forward,
}

internal data class PlayerAccumulatedSeekState(
    val direction: PlayerSeekDirection,
    val baselinePositionMs: Long,
    val amountMs: Long,
)

internal data class PendingPlayerP2pSwitch(
    val stream: StreamItem,
    val episode: MetaVideo?,
    val isAutoPlay: Boolean,
)
