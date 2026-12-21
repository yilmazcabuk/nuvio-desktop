package com.nuvio.app.features.debrid

import com.nuvio.app.features.streams.StreamItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class PrepareDebridStreams(
    private val resolver: ResolveDebridStream,
    private val snapshot: () -> DebridSettings,
    private val epochMs: () -> Long,
    private val budgetReached: () -> Unit = {},
    private val failed: (Exception) -> Unit = {},
) {
    private val budgetMutex = Mutex()
    private val minuteStarts = ArrayDeque<Long>()
    private val hourStarts = ArrayDeque<Long>()

    suspend fun prepare(
        streams: List<StreamItem>,
        season: Int?,
        episode: Int?,
        prioritize: (List<StreamItem>, Int) -> List<StreamItem>,
        onPrepared: (original: StreamItem, prepared: StreamItem) -> Unit,
    ) {
        val settings = snapshot()
        val limit = settings.instantPlaybackPreparationLimit
        if (!settings.canResolvePlayableLinks || limit <= 0) return

        val candidates = prioritize(streams.filter(resolver::shouldResolveToPlayableStream), limit)
        for (stream in candidates) {
            resolver.cachedPlayableStream(stream, season, episode)?.let { cached ->
                onPrepared(stream, cached)
                continue
            }

            if (!consumeBackgroundBudget()) {
                budgetReached()
                return
            }

            try {
                when (val result = resolver.resolveToPlayableStream(stream, season, episode)) {
                    is DirectDebridPlayableResult.Success -> {
                        if (result.stream.playableDirectUrl != null) {
                            onPrepared(stream, result.stream)
                        }
                    }
                    else -> Unit
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                failed(error)
            }
        }
    }

    private suspend fun consumeBackgroundBudget(): Boolean {
        val now = epochMs()
        return budgetMutex.withLock {
            minuteStarts.removeOlderThan(now - BACKGROUND_PREPARES_PER_MINUTE_WINDOW_MS)
            hourStarts.removeOlderThan(now - BACKGROUND_PREPARES_PER_HOUR_WINDOW_MS)
            if (
                minuteStarts.size >= MAX_BACKGROUND_PREPARES_PER_MINUTE ||
                hourStarts.size >= MAX_BACKGROUND_PREPARES_PER_HOUR
            ) {
                false
            } else {
                minuteStarts.addLast(now)
                hourStarts.addLast(now)
                true
            }
        }
    }
}

private const val MAX_BACKGROUND_PREPARES_PER_MINUTE = 6
private const val MAX_BACKGROUND_PREPARES_PER_HOUR = 30
private const val BACKGROUND_PREPARES_PER_MINUTE_WINDOW_MS = 60L * 1000L
private const val BACKGROUND_PREPARES_PER_HOUR_WINDOW_MS = 60L * 60L * 1000L

private fun ArrayDeque<Long>.removeOlderThan(cutoffMs: Long) {
    while (firstOrNull()?.let { it < cutoffMs } == true) {
        removeFirst()
    }
}
