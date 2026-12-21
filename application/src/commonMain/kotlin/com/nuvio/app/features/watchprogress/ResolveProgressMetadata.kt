package com.nuvio.app.features.watchprogress

import com.nuvio.app.features.details.MetaDetails
import com.nuvio.app.features.tracking.WatchProgressSource
import com.nuvio.app.features.tracking.providerId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

private const val WATCH_PROGRESS_METADATA_RESOLUTION_CONCURRENCY = 4
private const val WATCH_PROGRESS_METADATA_RESOLUTION_LIMIT = 64
private const val WATCH_PROGRESS_METADATA_FETCH_ATTEMPTS = 3
private const val WATCH_PROGRESS_METADATA_ENRICHMENT_MAX_ATTEMPTS = 3
private const val WATCH_PROGRESS_METADATA_RETRY_BASE_DELAY_MS = 750L
private data class RemoteMetadataResolutionResult(
    val key: WatchProgressMetadataKey,
    val entries: List<WatchProgressEntry>,
    val meta: MetaDetails?,
)

class ResolveProgressMetadata(
    private val lock: TransitionLock,
    private val fetch: suspend (WatchProgressMetadataKey) -> MetaDetails?,
    private val waitForRetry: suspend (Long) -> Unit = { delay(it) },
) {
    private val metadataEnrichmentAttempts = mutableMapOf<String, Int>()

    private fun isMetadataEnrichmentBackedOff(entry: WatchProgressEntry): Boolean =
        lock.locked {
            val attempts = metadataEnrichmentAttempts[entry.videoId] ?: 0
            attempts >= WATCH_PROGRESS_METADATA_ENRICHMENT_MAX_ATTEMPTS
        }

    private fun recordMetadataEnrichmentFailure(entries: List<WatchProgressEntry>) {
        lock.locked {
            entries.forEach { entry ->
                val attempts = (metadataEnrichmentAttempts[entry.videoId] ?: 0) + 1
                metadataEnrichmentAttempts[entry.videoId] = attempts
            }
        }
    }

    private fun recordMetadataEnrichmentSuccess(entries: List<WatchProgressEntry>) {
        lock.locked {
            entries.forEach { entry -> metadataEnrichmentAttempts.remove(entry.videoId) }
        }
    }

    fun clear() {
        lock.locked {
            metadataEnrichmentAttempts.clear()
        }
    }

    fun pending(entries: List<WatchProgressEntry>): Map<WatchProgressMetadataKey, List<WatchProgressEntry>> {
        val missingMetadataEntries = entries
            .filter(WatchProgressEntry::needsRemoteMetadataEnrichment)
            .filterNot { entry -> isMetadataEnrichmentBackedOff(entry) }
        val entriesToResolve = missingMetadataEntries.continueWatchingEntries(
            limit = WATCH_PROGRESS_METADATA_RESOLUTION_LIMIT,
        )
        return entriesToResolve
            .groupBy(WatchProgressEntry::metadataKey)
    }

    suspend fun resolve(
        source: WatchProgressSource,
        needsResolution: Map<WatchProgressMetadataKey, List<WatchProgressEntry>>,
        isCurrent: () -> Boolean,
        overlay: ProviderProgressMetadataOverlay,
        localEntry: (String) -> WatchProgressEntry?,
        upsertLocalEntry: (WatchProgressEntry) -> Unit,
        publish: () -> Unit,
        persist: () -> Unit,
    ) = coroutineScope {
        val semaphore = Semaphore(WATCH_PROGRESS_METADATA_RESOLUTION_CONCURRENCY)
        val resolutionResults = Channel<RemoteMetadataResolutionResult>(Channel.UNLIMITED)
        needsResolution.forEach { (key, entries) ->
            launch {
                val result = semaphore.withPermit {
                    fetchRemoteMetadataGroup(key = key, entries = entries)
                }
                resolutionResults.send(result)
            }
        }

        var resolvedEntries = 0
        repeat(needsResolution.size) {
            val result = resolutionResults.receive()
            ensureActive()
            if (!isCurrent()) return@coroutineScope
            val meta = result.meta
            if (meta == null) {
                recordMetadataEnrichmentFailure(result.entries)
                return@repeat
            }
            recordMetadataEnrichmentSuccess(result.entries)

            val appliedEntries = if (source.providerId == null) {
                var appliedLocalEntries = 0
                for (entry in result.entries) {
                    val current = localEntry(entry.resolvedProgressKey()) ?: continue
                    val enriched = enrichWatchProgressEntry(current = current, meta = meta)
                    if (enriched == current) continue
                    upsertLocalEntry(enriched)
                    appliedLocalEntries += 1
                }
                appliedLocalEntries
            } else if (overlay.put(source, result.key, meta)) {
                result.entries.size
            } else {
                0
            }
            if (appliedEntries == 0) return@repeat

            resolvedEntries += appliedEntries

            if (isCurrent()) {
                publish()
            }
        }
        resolutionResults.close()
        if (
            source.providerId == null &&
            resolvedEntries > 0 &&
            isCurrent()
        ) {
            persist()
        }
    }

    private suspend fun fetchRemoteMetadataGroup(
        key: WatchProgressMetadataKey,
        entries: List<WatchProgressEntry>,
    ): RemoteMetadataResolutionResult {
        var meta: MetaDetails? = null
        for (attempt in 1..WATCH_PROGRESS_METADATA_FETCH_ATTEMPTS) {
            if (attempt > 1) {
                val retryDelayMs = WATCH_PROGRESS_METADATA_RETRY_BASE_DELAY_MS *
                    (1L shl (attempt - 2))
                waitForRetry(retryDelayMs)
            }
            meta = try {
                fetch(key)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                null
            }
            if (meta != null) break
        }
        return RemoteMetadataResolutionResult(
            key = key,
            entries = entries,
            meta = meta,
        )
    }
}
