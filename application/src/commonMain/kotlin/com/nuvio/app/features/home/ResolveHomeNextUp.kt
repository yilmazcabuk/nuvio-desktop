package com.nuvio.app.features.home

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

sealed interface NextUpResolution<out Item> {
    data class Found<Item>(val item: Item) : NextUpResolution<Item>
    data object None : NextUpResolution<Nothing>
    data object Transient : NextUpResolution<Nothing>
}

/**
 * Publish the first shelf before starting deferred lookups. Only definitive results
 * may supersede a cached row. Returns true if a candidate needs another attempt.
 */
suspend fun <Item> resolveHomeNextUp(
    timeSource: TimeSource,
    candidates: List<CompletedSeriesCandidate>,
    cached: Map<String, Item>,
    resolve: suspend (CompletedSeriesCandidate) -> NextUpResolution<Item>,
    publish: suspend (resolved: Map<String, Item>, conclusiveIds: Set<String>) -> Unit,
): Boolean = coroutineScope {
    val pending = candidates.filterNot { it.content.id in cached }
    val plan = planHomeNextUpResolutionCandidates(pending)
    val resolved = cached.toMutableMap()
    val conclusive = cached.keys.toMutableSet()
    val semaphore = Semaphore(4)

    suspend fun resolveBatch(batch: List<CompletedSeriesCandidate>) {
        val results = Channel<Pair<String, NextUpResolution<Item>>>(Channel.UNLIMITED)
        batch.forEach { candidate ->
            launch {
                val result = try {
                    semaphore.withPermit { resolve(candidate) }
                } catch (cancelled: CancellationException) {
                    // A child can be cancelled independently of the requesting screen.
                    results.close(cancelled)
                    throw cancelled
                } catch (_: Throwable) {
                    NextUpResolution.Transient
                }
                results.send(candidate.content.id to result)
            }
        }

        var remaining = batch.size
        var lastPublish = timeSource.markNow()
        while (remaining > 0) {
            var changed = false
            var next = results.receive()
            while (true) {
                remaining--
                val (id, attempt) = next
                if (attempt != NextUpResolution.Transient) {
                    conclusive += id
                    changed = true
                    if (attempt is NextUpResolution.Found && resolved.size < HomeContinueWatchingMaxRecentProgressItems) {
                        resolved[id] = attempt.item
                    }
                }
                if (remaining == 0) break
                next = results.tryReceive().getOrNull()
                    ?: withTimeoutOrNull(400.milliseconds - lastPublish.elapsedNow()) { results.receive() }
                    ?: break
            }
            if (changed && remaining > 0) {
                lastPublish = timeSource.markNow()
                publish(resolved.toMap(), conclusive.toSet())
            }
            yield()
        }
        results.close()
        publish(resolved.toMap(), conclusive.toSet())
    }

    resolveBatch(plan.initialCandidates)
    if (plan.deferredCandidates.isNotEmpty()) resolveBatch(plan.deferredCandidates)
    pending.any { it.content.id !in conclusive }
}
