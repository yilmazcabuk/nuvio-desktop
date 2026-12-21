package com.nuvio.app.features.player

const val DEFAULT_STILL_WATCHING_EPISODE_THRESHOLD = 3
const val MIN_STILL_WATCHING_EPISODE_THRESHOLD = 2
const val MAX_STILL_WATCHING_EPISODE_THRESHOLD = 6

const val STILL_WATCHING_COUNTDOWN_SECONDS = 60

fun shouldEnterStillWatchingPrompt(
    stillWatchingEnabled: Boolean,
    autoPlayNextEpisodeEnabled: Boolean,
    nextEpisodeHasAired: Boolean,
    consecutiveAutoPlayCount: Int,
    threshold: Int,
): Boolean = stillWatchingEnabled &&
    autoPlayNextEpisodeEnabled &&
    nextEpisodeHasAired &&
    consecutiveAutoPlayCount >= threshold

fun nextConsecutiveAutoPlayCount(
    currentCount: Int,
    isAutoPlay: Boolean,
): Int = if (isAutoPlay) currentCount + 1 else 0
