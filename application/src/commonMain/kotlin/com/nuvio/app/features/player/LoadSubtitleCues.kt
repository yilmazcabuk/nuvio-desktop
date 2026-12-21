package com.nuvio.app.features.player

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

class LoadSubtitleCues(
    private val fetch: suspend (String, Map<String, String>) -> String,
    private val parse: (String, String) -> List<SubtitleSyncCue>,
) {
    fun shouldLoad(force: Boolean, cues: List<SubtitleSyncCue>, offline: Boolean): Boolean =
        !offline && (force || cues.isEmpty())

    suspend fun load(url: String, headers: Map<String, String>): Result<List<SubtitleSyncCue>> =
        try {
            val body = fetch(url, headers)
            currentCoroutineContext().ensureActive()
            Result.success(parse(body, url))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        }
}
