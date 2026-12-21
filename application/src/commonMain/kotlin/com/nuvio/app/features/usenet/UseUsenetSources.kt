package com.nuvio.app.features.usenet

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** Validate locally before probing. A failed probe is reported without exposing its raw error. */
suspend fun verifyUsenetIndexer(validate: () -> Unit, probe: suspend () -> Unit): Boolean =
    try {
        validate()
        probe()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

/** Begin preparing playback while indexers answer, even before the search flow is collected. */
fun <Update> searchUsenetSources(
    engineReady: Boolean,
    sourcesReady: Boolean,
    prewarm: () -> Unit,
    search: () -> Flow<Update>,
): Flow<Update> {
    if (!engineReady || !sourcesReady) return emptyFlow()
    prewarm()
    return search()
}

/**
 * Reuse bypasses a fresh search. Skip releases that failed since the link was saved, and
 * attribute a restored release to the original indexer when it can still be identified.
 */
fun <Stream : Any> restoreUsenetRelease(
    stream: Stream?,
    series: Boolean,
    unplayable: (Stream) -> Boolean,
    indexerId: () -> String?,
    remember: (Stream, String, ContentKind) -> Unit,
): Stream? {
    if (stream == null || unplayable(stream)) return null
    indexerId()?.let { remember(stream, it, if (series) ContentKind.SHOW else ContentKind.MOVIE) }
    return stream
}
