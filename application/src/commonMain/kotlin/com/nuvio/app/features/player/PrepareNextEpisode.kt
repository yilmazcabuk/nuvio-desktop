package com.nuvio.app.features.player

import com.nuvio.app.features.streams.StreamAutoPlayMode
import com.nuvio.app.features.streams.StreamItem
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

interface NextEpisodeSources<F : Any> {
    val updates: Flow<NextEpisodeStreams>
    fun current(): NextEpisodeStreams
    fun load(forceRefresh: Boolean)
    fun coordinator(playback: NextEpisodePlayback): NextEpisodeStreamSelectionCoordinator
    suspend fun resolve(stream: StreamItem): PlayerSourceResolveAttempt<StreamItem, F>
    fun nextCandidate(failed: StreamItem, triedKeys: Set<String>): StreamItem?
}

data class PreparedEpisode(val stream: StreamItem, val tried: PlayerSourceFallbackTried)

suspend fun <F : Any> prepareNextEpisode(
    sources: NextEpisodeSources<F>,
    playback: NextEpisodePlayback,
    timeoutSeconds: Int,
    maxFallbackSources: Int,
    onFailure: (F) -> Unit,
): PreparedEpisode? {
    sources.load(forceRefresh = false)
    if (playback.mode == StreamAutoPlayMode.MANUAL) return null
    val first = awaitNextEpisodeStream(sources, sources.coordinator(playback), timeoutSeconds) ?: return null
    val run = resolveWithSourceFallback(
        first = first,
        identity = StreamItem::playerSourceIdentityKey,
        maxSources = maxFallbackSources,
        resolve = sources::resolve,
        nextCandidate = sources::nextCandidate,
    )
    run.failure?.let {
        onFailure(it)
        sources.load(forceRefresh = true)
    }
    return run.resolved?.let { PreparedEpisode(it, run.tried) }
}

private const val HARD_TIMEOUT_MS = 120_000L

/** Give preferred sources a head start. Waiting for a match after that delay has its own deadline. */
private suspend fun awaitNextEpisodeStream(
    sources: NextEpisodeSources<*>,
    coordinator: NextEpisodeStreamSelectionCoordinator,
    timeoutSeconds: Int,
): StreamItem? = coroutineScope {
    val settled = CompletableDeferred<NextEpisodeStreamSelectionDecision>()
    fun consider(decision: NextEpisodeStreamSelectionDecision) {
        if (decision != NextEpisodeStreamSelectionDecision.Waiting) settled.complete(decision)
    }

    val observer = launch {
        sources.updates.collect { consider(coordinator.onStreamsChanged(it)) }
    }
    try {
        if (timeoutSeconds in 1..30) {
            withTimeoutOrNull(timeoutSeconds * 1_000L) { settled.await() }
        }
        consider(coordinator.onSelectionDelayElapsed(sources.current()))
        val decision = withTimeoutOrNull(HARD_TIMEOUT_MS) { settled.await() }
            ?: coordinator.onSelectionDelayElapsed(sources.current())
        (decision as? NextEpisodeStreamSelectionDecision.Selected)?.stream
    } finally {
        observer.cancel()
    }
}

suspend fun countDownNextEpisode(onTick: (Int) -> Unit) {
    for (seconds in 3 downTo 1) {
        onTick(seconds)
        delay(1_000L)
    }
}
