package com.nuvio.app.features.autosync

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

sealed interface SubtitleSyncResult {
    data object Superseded : SubtitleSyncResult
    data object AudioFallback : SubtitleSyncResult
    data class Failed(val state: AutoSyncState) : SubtitleSyncResult
    data class Applied(val url: String, val replacementPath: String?) : SubtitleSyncResult
}

/** Resolve one selection. A restored track gets the first chance before searching alternatives. */
suspend fun syncSelectedSubtitle(
    url: String,
    scope: AutoSyncCandidateScope,
    search: suspend (AutoSyncCandidateScope, (AutoSyncAnalysisOutcome) -> Unit) -> AutoSyncResolvedTimeline?,
    isCurrent: () -> Boolean,
    toleranceMs: () -> Int,
    writeRetimed: suspend (AutoSyncResolvedTimeline) -> String?,
    takeOverWithAudio: () -> Boolean,
): SubtitleSyncResult {
    var outcome: AutoSyncAnalysisOutcome? = null
    var match = search(scope) { outcome = it }
    currentCoroutineContext().ensureActive()
    if (!isCurrent()) return SubtitleSyncResult.Superseded
    if (match == null && scope.searchAfterSelectedFailed(outcome)) {
        match = search(AutoSyncCandidateScope.STARTUP_SEARCH) { outcome = it }
        currentCoroutineContext().ensureActive()
        if (!isCurrent()) return SubtitleSyncResult.Superseded
    }
    if (match == null) {
        if (outcome != AutoSyncAnalysisOutcome.SUBTITLE_UNAVAILABLE && takeOverWithAudio()) {
            return SubtitleSyncResult.AudioFallback
        }
        return SubtitleSyncResult.Failed(outcome.toFailureState())
    }

    val tolerance = toleranceMs()
    if (tolerance > 0 && match.subtitleUrl == url && match.timeline.maxAlignmentShiftMs() <= tolerance) {
        return SubtitleSyncResult.Applied(url, replacementPath = null)
    }
    val path = writeRetimed(match)
    currentCoroutineContext().ensureActive()
    if (!isCurrent()) return SubtitleSyncResult.Superseded
    return if (path == null) SubtitleSyncResult.Failed(AutoSyncState.FAILED)
    else SubtitleSyncResult.Applied(match.subtitleUrl, path)
}
