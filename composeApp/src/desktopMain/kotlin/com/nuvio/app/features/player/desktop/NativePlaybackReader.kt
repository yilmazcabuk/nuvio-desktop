package com.nuvio.app.features.player.desktop

import androidx.compose.ui.unit.IntSize
import com.nuvio.app.features.player.PlayerPlaybackSnapshot

internal data class NativePlaybackSample(val snapshot: PlayerPlaybackSnapshot, val isActive: Boolean) {
    companion object {
        val Unavailable = NativePlaybackSample(PlayerPlaybackSnapshot(), isActive = false)
    }
}

/** Called under the controller's state read lock. The JNI target is reused across samples. */
internal class NativePlaybackReader(
    private val readState: (Long, DoubleArray) -> Boolean,
    private val readProperty: (Long, String) -> String,
) {
    private val values = DoubleArray(8)
    private var size = IntSize.Zero
    private var videoRevision = 0L
    private var player = 0L

    fun read(handle: Long): NativePlaybackSample {
        if (!readState(handle, values)) return NativePlaybackSample.Unavailable
        // Same wire order as player_bridge.cpp readPlaybackState.
        val paused = values[4] != 0.0
        val ended = values[5] != 0.0
        val loading = values[6] != 0.0
        val revision = values[7].toLong()
        if (handle != player || revision != videoRevision || size == IntSize.Zero) {
            size = desktopMpvVideoSize { name -> readProperty(handle, name) }
            player = handle
            videoRevision = revision
        }
        // Keep sampling while buffering even though the picture isn't moving.
        val active = !paused && !ended
        return NativePlaybackSample(
            snapshot = PlayerPlaybackSnapshot(
                isLoading = loading,
                isPlaying = active && !loading,
                isEnded = ended,
                durationMs = values[0].toLong(),
                positionMs = values[1].toLong(),
                bufferedPositionMs = values[2].toLong(),
                playbackSpeed = values[3].toFloat(),
                videoWidth = size.width,
                videoHeight = size.height,
            ),
            isActive = active,
        )
    }
}
