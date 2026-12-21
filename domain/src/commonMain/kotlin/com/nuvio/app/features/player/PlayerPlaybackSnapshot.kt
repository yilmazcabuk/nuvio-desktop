package com.nuvio.app.features.player

data class PlayerPlaybackSnapshot(
    val isLoading: Boolean = true,
    /** The engine is still opening the source and has not read its tracks yet. */
    val isOpening: Boolean = isLoading,
    val isPlaying: Boolean = false,
    val isEnded: Boolean = false,
    val durationMs: Long = 0L,
    val positionMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val playbackSpeed: Float = 1f,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
)
