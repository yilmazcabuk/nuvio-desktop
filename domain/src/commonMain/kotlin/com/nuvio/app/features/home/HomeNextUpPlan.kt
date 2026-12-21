package com.nuvio.app.features.home

import com.nuvio.app.features.watching.domain.WatchingCompletedEpisode
import com.nuvio.app.features.watching.domain.WatchingContentRef
import com.nuvio.app.features.watching.domain.WatchingProgressRecord
import com.nuvio.app.features.watching.domain.isMalformedNextUpSeedContentId
import com.nuvio.app.features.watchprogress.isSeriesTypeForContinueWatching

const val HomeContinueWatchingMaxRecentProgressItems = 300
const val HomeNextUpInitialResolutionLimit = 32

data class CompletedSeriesCandidate(
    val content: WatchingContentRef,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val markedAtEpochMs: Long,
)

data class HomeNextUpResolutionPlan(
    val initialCandidates: List<CompletedSeriesCandidate>,
    val deferredCandidates: List<CompletedSeriesCandidate>,
)

fun planHomeNextUpResolutionCandidates(
    candidates: List<CompletedSeriesCandidate>,
): HomeNextUpResolutionPlan =
    HomeNextUpResolutionPlan(
        initialCandidates = candidates.take(HomeNextUpInitialResolutionLimit),
        deferredCandidates = candidates.drop(HomeNextUpInitialResolutionLimit),
    )

fun filterHomeNextUpCandidatesForContinueWatchingWindow(
    candidates: List<CompletedSeriesCandidate>,
    cutoffEpochMs: Long?,
): List<CompletedSeriesCandidate> = cutoffEpochMs
    ?.let { cutoff -> candidates.filter { candidate -> candidate.markedAtEpochMs >= cutoff } }
    ?: candidates

fun nextUpRetryDelayMs(attempt: Int): Long? =
    if (attempt in 0 until 3) 1_500L * (1L shl attempt) else null

fun isHomeNextUpEpisode(type: String, id: String, season: Int?, episode: Int?): Boolean =
    type.isSeriesTypeForContinueWatching() && season != null && season != 0 && episode != null &&
        !isMalformedNextUpSeedContentId(id)

fun homeNextUpCandidates(
    completions: Map<WatchingContentRef, WatchingCompletedEpisode>,
): List<CompletedSeriesCandidate> =
    completions.mapNotNull { (content, completed) ->
        if (!isHomeNextUpEpisode(content.type, content.id, completed.seasonNumber, completed.episodeNumber)) {
            return@mapNotNull null
        }
        CompletedSeriesCandidate(content, completed.seasonNumber, completed.episodeNumber, completed.markedAtEpochMs)
    }.sortedWith(
        compareByDescending<CompletedSeriesCandidate> { it.markedAtEpochMs }
            .thenByDescending { it.seasonNumber }
            .thenByDescending { it.episodeNumber },
    )

fun suppressedHomeNextUpSeries(
    inProgress: List<WatchingProgressRecord>,
    completions: List<CompletedSeriesCandidate>,
): Set<String> {
    val latestCompletion = completions.groupingBy { it.content.id }
        .fold(Long.MIN_VALUE) { latest, candidate -> maxOf(latest, candidate.markedAtEpochMs) }
    return inProgress.asSequence()
        .filter { it.content.type.isSeriesTypeForContinueWatching() && it.content.id.isNotBlank() }
        .filter { it.lastUpdatedEpochMs >= (latestCompletion[it.content.id] ?: Long.MIN_VALUE) }
        .map { it.content.id }
        .toSet()
}
