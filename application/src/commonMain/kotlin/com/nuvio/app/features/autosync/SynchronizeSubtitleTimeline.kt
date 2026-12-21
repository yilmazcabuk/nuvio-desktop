package com.nuvio.app.features.autosync

import com.nuvio.app.features.player.SubtitleLanguageMatching
import com.nuvio.app.features.player.SubtitleSyncCue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val MIN_SELECTED_CUES = 1
private const val MAX_PARALLEL_ALTERNATIVE_DOWNLOADS = 6
private const val MAX_PARALLEL_ALTERNATIVE_PARSES = 2
private const val MAX_PARALLEL_ALTERNATIVE_MATCHES = 2

private const val REFERENCE_SEARCH_CHECKPOINT = 2

private const val MAX_UNMATCHED_PREFLIGHT_REFERENCES = 4

private const val FALLBACK_CANDIDATE_POLL_MS = 250L
private const val FALLBACK_CANDIDATE_WAIT_MS = 10_000L

private const val MIN_INDEXED_REFERENCE_SPAN_MS = 45_000L

private const val LIVE_REFERENCE_WAIT_MS = 12_000L
private const val SPARSE_LIVE_REFERENCE_WAIT_MS = 60_000L
private const val MIN_SPARSE_LIVE_REFERENCE_CUES = 8
private const val MIN_SPARSE_LIVE_REFERENCE_SPAN_MS = 30_000L
private const val LIVE_REFERENCE_POLL_MS = 500L
private const val MIN_LIVE_REFERENCE_CUES = 20
private const val MIN_LIVE_REFERENCE_SPAN_RATIO = 0.80

private const val HTTP_429_RETRY_DELAY_MS = 900L
private const val SUBTITLE_DOWNLOAD_TIMEOUT_MS = 15_000L
private const val MAX_SUBTITLE_RESPONSE_BYTES = 4 * 1024 * 1024
private const val MAX_PARSED_SUBTITLE_CACHE_ENTRIES = 8

/**
 * AutoSync V2, shared by every platform.
 *
 * V2 first performs a cheap fixed-scale delay-only check. If one constant offset
 * is strong and stable across the movie, it validates that hypothesis structurally
 * and applies one uniform shift. Otherwise it discovers the whole-film affine
 * transform and runs cue/group DP retiming.
 */
class SynchronizeSubtitleTimeline(private val sources: SubtitleSyncSources) {
    private val preflightChecks = AutoSyncDelayPreflight(sources.newLock())
    private val parsedSubtitleCacheLock = sources.newLock()
    private val parsedSubtitleCache =
        AutoSyncLruCache<ParsedSubtitleCacheKey, CachedParsedSubtitle>(MAX_PARSED_SUBTITLE_CACHE_ENTRIES)


    private val preparedIndexedRefLock = sources.newLock()
    private val preparedIndexedRefCache = ArrayList<PreparedIndexedRefEntry>(2)
    private val preparedIndexedRefInFlight =
        ArrayList<Pair<IndexedEmbeddedTimeline, kotlinx.coroutines.CompletableDeferred<PreparedIndexedReferences>>>(2)

    private class PreparedIndexedRefEntry(
        val timeline: IndexedEmbeddedTimeline,
        val prepared: PreparedIndexedReferences,
    )

    private data class PreparedIndexedReferences(
        val referenceTracks: List<ReferenceTrack>,
        val forcedFallbackTracks: List<ReferenceTrack>,
        val activityCache: MutableMap<String, AutoSyncTimelineRetimer.PreparedActivity?>,
    )

    suspend fun warmIndexedReferences(indexedTimeline: IndexedEmbeddedTimeline) {
        if (indexedTimeline.tracks.isEmpty()) return
        prepareIndexedReferences(indexedTimeline)
    }

    private suspend fun prepareIndexedReferences(
        indexedTimeline: IndexedEmbeddedTimeline,
    ): PreparedIndexedReferences {
        val owned = kotlinx.coroutines.CompletableDeferred<PreparedIndexedReferences>()
        val existing: kotlinx.coroutines.CompletableDeferred<PreparedIndexedReferences>? =
            preparedIndexedRefLock.withLock {
                for (i in preparedIndexedRefCache.indices) {
                    val entry = preparedIndexedRefCache[i]
                    if (entry.timeline === indexedTimeline) {
                        if (i != preparedIndexedRefCache.lastIndex) {
                            preparedIndexedRefCache.removeAt(i)
                            preparedIndexedRefCache.add(entry)
                        }
                        return@withLock kotlinx.coroutines.CompletableDeferred(entry.prepared)
                    }
                }
                for (i in preparedIndexedRefInFlight.indices) {
                    val pair = preparedIndexedRefInFlight[i]
                    if (pair.first === indexedTimeline) {
                        return@withLock pair.second
                    }
                }
                preparedIndexedRefInFlight.add(indexedTimeline to owned)
                null
            }

        if (existing != null) {
            return try {
                existing.await()
            } catch (cancel: CancellationException) {
                currentCoroutineContext().ensureActive()
                prepareIndexedReferences(indexedTimeline)
            }
        }

        try {
            val profiles = indexedTimeline.tracks.map(::buildReferenceProfile)
            fun toTracks(list: List<ReferenceProfile>): List<ReferenceTrack> =
                orderReferenceProfiles(list).map { it.track.copy(cues = it.track.cues.toList()) }

            val preferred = profiles.filter {
                it.fullDialogue && it.cueCount >= MIN_FULL_DIALOGUE_CUES && it.spanMs >= MIN_INDEXED_REFERENCE_SPAN_MS
            }
            val lowDensity = profiles.filter {
                it.lowDensityDialogueCandidate && it.spanMs >= MIN_INDEXED_REFERENCE_SPAN_MS
            }
            val sparse = profiles.filter {
                (it.forcedCandidate || it.unflaggedSparseCandidate) && it.spanMs >= MIN_INDEXED_REFERENCE_SPAN_MS
            }.distinctBy { it.track.key }

            val (rawRefs, rawForced) = when {
                preferred.isNotEmpty() -> toTracks(preferred) to toTracks(sparse)
                lowDensity.isNotEmpty() -> {
                    val keys = lowDensity.mapTo(hashSetOf()) { it.track.key }
                    toTracks(lowDensity) to toTracks(sparse.filterNot { it.track.key in keys })
                }
                else -> toTracks(sparse) to emptyList()
            }

            val activityCache = mutableMapOf<String, AutoSyncTimelineRetimer.PreparedActivity?>()
            val (referenceTracks, forcedFallbackTracks) = filterOutliersAndDeduplicate(
                referenceTracks = rawRefs,
                forcedFallbackTracks = rawForced,
                activityCache = activityCache,
            )

            val prepared = PreparedIndexedReferences(
                referenceTracks = referenceTracks,
                forcedFallbackTracks = forcedFallbackTracks,
                activityCache = activityCache,
            )
            preparedIndexedRefLock.withLock {
                preparedIndexedRefCache.removeAll { it.timeline === indexedTimeline }
                if (preparedIndexedRefCache.size >= 2) preparedIndexedRefCache.removeAt(0)
                preparedIndexedRefCache.add(PreparedIndexedRefEntry(indexedTimeline, prepared))
            }
            owned.complete(prepared)
            return prepared
        } finally {
            preparedIndexedRefLock.withLock {
                preparedIndexedRefInFlight.removeAll { it.second === owned }
            }
            owned.cancel()
        }
    }

    private suspend fun filterOutliersAndDeduplicate(
        referenceTracks: List<ReferenceTrack>,
        forcedFallbackTracks: List<ReferenceTrack>,
        activityCache: MutableMap<String, AutoSyncTimelineRetimer.PreparedActivity?>,
    ): Pair<List<ReferenceTrack>, List<ReferenceTrack>> {
        var refs = referenceTracks
        if (refs.size >= 3) {
            val consistencyContext = currentCoroutineContext()
            val checkedTracks = refs.take(AutoSyncReferenceConsistency.MAX_CHECKED_REFERENCES)
            val outliers = withContext(sources.cpuDispatcher) {
                AutoSyncReferenceConsistency.findOutliers(
                    references = checkedTracks.mapNotNull { track ->
                        preflightChecks.preparedReferenceActivity(track, activityCache)?.let {
                            AutoSyncReferenceConsistency.Reference(track.key, it, track.cues.size)
                        }
                    },
                    cancellationCheck = { consistencyContext.ensureActive() },
                )
            }
            if (outliers.isNotEmpty()) refs = refs.filterNot { it.key in outliers }
        }
        return deduplicateReferenceTracks(refs) to deduplicateReferenceTracks(forcedFallbackTracks)
    }

    suspend fun findTimelineRetime(
        sourceKey: String,
        selectedSubtitleUrl: String,
        selectedSubtitleHeaders: Map<String, String>,
        selectedSubtitleBodyDeferred: Deferred<String?>? = null,
        preferredLanguage: String?,
        alternativeSubtitles: List<AutoSyncSubtitleCandidate> = emptyList(),
        alternativeSubtitlesProvider: (() -> List<AutoSyncSubtitleCandidate>)? = null,
        onReferenceReady: () -> Unit = {},
        onNoSubtitleTracks: () -> Unit = {},
        onAnalysisOutcome: ((AutoSyncAnalysisOutcome) -> Unit)? = null,
        sourceHeaders: Map<String, String> = emptyMap(),
        /** False when the player does not feed [LiveSubtitleTracks] (libmpv): indexed references only. */
        allowLiveReference: Boolean = true,
    ): AutoSyncResolvedTimeline? {
        val aggressiveMode = sources.aggressiveMode

        val result = supervisorScope {
            val indexedTimelineDeferred = async {
                sources.load(
                    sourceUrl = sourceKey,
                    sourceHeaders = sourceHeaders,
                )
            }
            val selectedSubtitleDeferred = async {
                val sharedBody = if (selectedSubtitleBodyDeferred != null) {
                    try {
                        selectedSubtitleBodyDeferred.await()
                    } catch (cancel: CancellationException) {
                        // If only the shared acquisition was cancelled, treat it as unavailable.
                        // If this matcher coroutine itself is cancelled, keep cancellation prompt.
                        currentCoroutineContext().ensureActive()
                        null
                    }
                } else {
                    null
                }

                if (selectedSubtitleBodyDeferred != null) {
                    sharedBody?.let { body ->
                        loadSelectedSubtitle(
                            url = selectedSubtitleUrl,
                            headers = selectedSubtitleHeaders,
                            rawBodyOverride = body,
                        )
                    }
                } else {
                    loadSelectedSubtitle(
                        url = selectedSubtitleUrl,
                        headers = selectedSubtitleHeaders,
                        languageHint = preferredLanguage,
                    )
                }
            }

            // Overlap same-language candidate downloads with embedded timeline indexing.
            // Scoring remains entirely V2.
            val alternativeDownloadSemaphore = Semaphore(MAX_PARALLEL_ALTERNATIVE_DOWNLOADS)
            val alternativeParseSemaphore = Semaphore(MAX_PARALLEL_ALTERNATIVE_PARSES)
            val prefetchedAlternativeLoads =
                linkedMapOf<String, Deferred<LoadedSubtitle?>>()

            fun currentPrefetchCandidates(): List<AutoSyncSubtitleCandidate> {
                val snapshot =
                    (alternativeSubtitlesProvider?.invoke() ?: alternativeSubtitles)
                        .distinctBy { it.url }
                val language =
                    snapshot.firstOrNull { it.url == selectedSubtitleUrl }
                        ?.language
                        ?.takeIf { it.isNotBlank() }
                        ?: preferredLanguage?.takeIf { it.isNotBlank() }

                return snapshot
                    .asSequence()
                    .filter { it.url.isNotBlank() && it.url != selectedSubtitleUrl }
                    .filter { candidate ->
                        language.isNullOrBlank() ||
                            SubtitleLanguageMatching.matchesLanguageCode(
                                candidate.language,
                                language,
                            )
                    }
                    .distinctBy { it.url }
                    .toList()
            }

            fun fillPrefetchSlots() {
                if (indexedTimelineDeferred.isCompleted) return

                var activeCount =
                    prefetchedAlternativeLoads.values.count { !it.isCompleted }
                val candidates = currentPrefetchCandidates()

                for (candidate in candidates) {
                    if (
                        indexedTimelineDeferred.isCompleted ||
                        activeCount >= MAX_PARALLEL_ALTERNATIVE_DOWNLOADS
                    ) {
                        break
                    }
                    if (candidate.url in prefetchedAlternativeLoads) continue

                    prefetchedAlternativeLoads[candidate.url] = async {
                        loadSelectedSubtitle(
                            url = candidate.url,
                            headers = emptyMap(),
                            languageHint = candidate.language,
                            downloadSemaphore = alternativeDownloadSemaphore,
                            parseSemaphore = alternativeParseSemaphore,
                        )
                    }
                    activeCount++
                }
            }

            while (!indexedTimelineDeferred.isCompleted) {
                fillPrefetchSlots()
                if (indexedTimelineDeferred.isCompleted) break

                val activePrefetches =
                    prefetchedAlternativeLoads.values.filterNot { it.isCompleted }

                if (activePrefetches.size < MAX_PARALLEL_ALTERNATIVE_DOWNLOADS) {
                    // Candidate providers can populate after AutoSync starts. Poll only while
                    // there is spare capacity; a full prefetch set already has useful work.
                    withTimeoutOrNull(FALLBACK_CANDIDATE_POLL_MS) {
                        select<Unit> {
                            indexedTimelineDeferred.onAwait { }
                            activePrefetches.forEach { job ->
                                job.onAwait { }
                            }
                        }
                    }
                } else {
                    select<Unit> {
                        indexedTimelineDeferred.onAwait { }
                        activePrefetches.forEach { job ->
                            job.onAwait { }
                        }
                    }
                }
            }

            val indexedTimeline = indexedTimelineDeferred.await()
            var selectedResolved = selectedSubtitleDeferred.isCompleted
            var selected =
                if (selectedResolved) {
                    selectedSubtitleDeferred.await()
                } else {
                    null
                }
            suspend fun consumeSelectedIfCompleted(): Boolean {
                if (selectedResolved) {
                    return true
                }
                if (!selectedSubtitleDeferred.isCompleted) return false

                selected = selectedSubtitleDeferred.await()
                selectedResolved = true
                return true
            }

            fun currentExternalCandidates(): List<AutoSyncSubtitleCandidate> =
                (alternativeSubtitlesProvider?.invoke() ?: alternativeSubtitles)
                    .distinctBy { it.url }

            fun selectedLanguage(
                candidates: List<AutoSyncSubtitleCandidate>,
            ): String? =
                candidates.firstOrNull { it.url == selectedSubtitleUrl }
                    ?.language
                    ?.takeIf { it.isNotBlank() }
                    ?: preferredLanguage?.takeIf { it.isNotBlank() }

            fun sameLanguageAlternatives(
                candidates: List<AutoSyncSubtitleCandidate>,
                language: String?,
            ): List<AutoSyncSubtitleCandidate> =
                candidates
                    .asSequence()
                    .filter { it.url.isNotBlank() && it.url != selectedSubtitleUrl }
                    .filter { candidate ->
                        language.isNullOrBlank() ||
                            SubtitleLanguageMatching.matchesLanguageCode(
                                candidate.language,
                                language,
                            )
                    }
                    .distinctBy { it.url }
                    .toList()

            var availableCandidates = currentExternalCandidates()
            var language = selectedLanguage(availableCandidates)
            var alternatives = sameLanguageAlternatives(availableCandidates, language)

            suspend fun awaitSameLanguageAlternatives() {
                if (
                    alternativeSubtitlesProvider == null ||
                    alternatives.isNotEmpty() ||
                    selected != null
                ) {
                    return
                }

                val waitStartedMs = sources.elapsedMs()
                while (alternatives.isEmpty() && selected == null) {
                    availableCandidates = currentExternalCandidates()
                    language = selectedLanguage(availableCandidates)
                    alternatives = sameLanguageAlternatives(availableCandidates, language)
                    if (alternatives.isNotEmpty()) break
                    if (consumeSelectedIfCompleted() && selected != null) break

                    val elapsedMs = sources.elapsedMs() - waitStartedMs
                    val remainingMs = FALLBACK_CANDIDATE_WAIT_MS - elapsedMs
                    if (remainingMs <= 0L) break
                    val waitSliceMs = minOf(FALLBACK_CANDIDATE_POLL_MS, remainingMs)

                    if (!selectedResolved) {
                        // Polling the provider must not hide a selected request that becomes
                        // usable in the meantime. Timeout only cancels this waiter, not the
                        // selected deferred itself.
                        withTimeoutOrNull(waitSliceMs) {
                            selectedSubtitleDeferred.await()
                        }
                        consumeSelectedIfCompleted()
                    } else {
                        delay(waitSliceMs)
                    }
                }

            }

            if (selected == null) {
                awaitSameLanguageAlternatives()
            }

            var seedTarget = selected?.cues

            if (seedTarget.isNullOrEmpty()) {
                val pendingSeedLoads = linkedMapOf<String, Deferred<LoadedSubtitle?>>()

                if (!selectedResolved) {
                    pendingSeedLoads[selectedSubtitleUrl] = selectedSubtitleDeferred
                }
                alternatives.forEach { candidate ->
                    prefetchedAlternativeLoads[candidate.url]?.let { job ->
                        pendingSeedLoads.autoSyncPutIfAbsent(candidate.url, job)
                    }
                }

                if (
                    pendingSeedLoads.keys.none { it != selectedSubtitleUrl } &&
                    alternatives.isNotEmpty()
                ) {
                    val candidate = alternatives
                        .firstOrNull { it.url !in prefetchedAlternativeLoads }
                    if (candidate != null) {
                        val job = async {
                            loadSelectedSubtitle(
                                url = candidate.url,
                                headers = emptyMap(),
                                languageHint = candidate.language,
                                downloadSemaphore = alternativeDownloadSemaphore,
                                parseSemaphore = alternativeParseSemaphore,
                            )
                        }
                        prefetchedAlternativeLoads[candidate.url] = job
                        pendingSeedLoads[candidate.url] = job
                    }
                }

                while (seedTarget.isNullOrEmpty() && pendingSeedLoads.isNotEmpty()) {
                    val completed = select<Pair<String, LoadedSubtitle?>> {
                        pendingSeedLoads.forEach { (url, job) ->
                            job.onAwait { url to it }
                        }
                    }
                    pendingSeedLoads.remove(completed.first)

                    if (completed.first == selectedSubtitleUrl) {
                        selectedResolved = true
                        selected = completed.second
                    }

                    completed.second?.let { loaded ->
                        seedTarget = loaded.cues
                    }
                }
            }

            // Preserve the original selected-subtitle fallback when every speculative seed
            // failed, but always consume an already-completed result instead of skipping it.
            if (seedTarget.isNullOrEmpty() && !selectedResolved) {
                selected = selectedSubtitleDeferred.await()
                selectedResolved = true
                seedTarget = selected?.cues
            }

            if (seedTarget.isNullOrEmpty()) {
                prefetchedAlternativeLoads.values.forEach { it.cancel() }
                selectedSubtitleDeferred.cancel()
                onAnalysisOutcome?.invoke(AutoSyncAnalysisOutcome.SUBTITLE_UNAVAILABLE)
                return@supervisorScope null
            }

            var referenceTracks: List<ReferenceTrack> = emptyList()
            var forcedFallbackTracks: List<ReferenceTrack> = emptyList()
            var referenceActivityCache =
                mutableMapOf<String, AutoSyncTimelineRetimer.PreparedActivity?>()
            var usedIndexedReferences = false

            if (indexedTimeline != null && indexedTimeline.tracks.isNotEmpty()) {
                val preparedIndexed = prepareIndexedReferences(indexedTimeline)
                referenceTracks = preparedIndexed.referenceTracks
                forcedFallbackTracks = preparedIndexed.forcedFallbackTracks
                referenceActivityCache = preparedIndexed.activityCache
                usedIndexedReferences = referenceTracks.isNotEmpty()
            }

            if (referenceTracks.isEmpty() && allowLiveReference) {
                val useSparseLiveReference =
                    indexedTimeline?.source == "matroska-cues-no-subtitle-entries"
                val liveSelection = awaitNearCompleteLiveReferences(
                    sourceKey = sourceKey,
                    preferredLanguage = preferredLanguage,
                    target = seedTarget,
                    waitMs = when {
                        useSparseLiveReference -> SPARSE_LIVE_REFERENCE_WAIT_MS
                        indexedTimeline?.skipLiveFallbackWait == true -> 0L
                        else -> LIVE_REFERENCE_WAIT_MS
                    },
                    allowSparseLiveReference = useSparseLiveReference,
                )
                referenceTracks = liveSelection.primary
                forcedFallbackTracks = liveSelection.forcedFallback
            }

            if (referenceTracks.isEmpty()) {
                val noSubtitleTracks = indexedTimeline?.noSubtitleTracks == true
                if (noSubtitleTracks) {
                    onNoSubtitleTracks()
                    onAnalysisOutcome?.invoke(AutoSyncAnalysisOutcome.NO_SUBTITLE_TRACKS)
                } else {
                    onAnalysisOutcome?.invoke(AutoSyncAnalysisOutcome.NO_USABLE_REFERENCE)
                }
                prefetchedAlternativeLoads.values.forEach { it.cancel() }
                selectedSubtitleDeferred.cancel()
                return@supervisorScope null
            }

            onReferenceReady()

            if (!usedIndexedReferences) {
                val filtered = filterOutliersAndDeduplicate(
                    referenceTracks = referenceTracks,
                    forcedFallbackTracks = forcedFallbackTracks,
                    activityCache = referenceActivityCache,
                )
                referenceTracks = filtered.first
                forcedFallbackTracks = filtered.second
            }

            // The Nuvio-selected subtitle is usually automatic, so treat it as one timing
            // candidate rather than giving it expensive V2 priority. Consume any completion
            // that occurred while reference preparation was running before refreshing providers.
            consumeSelectedIfCompleted()
            awaitSameLanguageAlternatives()

            val selectedCandidateMetadata =
                availableCandidates.firstOrNull { it.url == selectedSubtitleUrl }
                    ?: AutoSyncSubtitleCandidate(
                        url = selectedSubtitleUrl,
                        language = language ?: preferredLanguage.orEmpty(),
                        name = "Selected",
                    )

            // Put the selected subtitle into the same pool. It remains eligible, but is no
            // longer privileged merely because Nuvio auto-selected it.
            alternatives = (alternatives + selectedCandidateMetadata)
                .distinctBy { it.url }

            val pipelineContext = currentCoroutineContext()

            val candidateByUrl = linkedMapOf<String, AutoSyncSubtitleCandidate>()
            val candidateOrder = linkedMapOf<String, Int>()
            var nextCandidateIndex = 0

            fun registerCandidate(candidate: AutoSyncSubtitleCandidate) {
                if (candidate.url.isBlank() || candidate.url in candidateByUrl) return
                candidateByUrl[candidate.url] = candidate
                candidateOrder[candidate.url] = nextCandidateIndex++
            }

            alternatives.forEach(::registerCandidate)

            fun refreshCandidatePool() {
                if (alternativeSubtitlesProvider == null) return
                availableCandidates = currentExternalCandidates()
                language = selectedLanguage(availableCandidates)
                val refreshed =
                    sameLanguageAlternatives(availableCandidates, language) +
                        selectedCandidateMetadata
                refreshed.distinctBy { it.url }.forEach(::registerCandidate)
            }

            val loadedByUrl = mutableMapOf<String, LoadedSubtitle>()
            val scheduledUrls = hashSetOf<String>()
            val activeLoads = linkedMapOf<String, Deferred<LoadedSubtitle?>>()

            // Do not starve an already-parsed selected subtitle behind speculative prefetches.
            // This changes only readiness order; matching and scoring remain identical.
            if (selected != null) {
                activeLoads[selectedSubtitleUrl] = selectedSubtitleDeferred
                scheduledUrls += selectedSubtitleUrl
            }

            prefetchedAlternativeLoads.forEach { (url, job) ->
                if (url in candidateByUrl) {
                    activeLoads[url] = job
                    scheduledUrls += url
                } else {
                    job.cancel()
                }
            }

            fun headersForCandidate(url: String): Map<String, String> =
                if (url == selectedSubtitleUrl) selectedSubtitleHeaders else emptyMap()

            fun scheduleMoreLoads() {
                refreshCandidatePool()
                val candidatesToSchedule = candidateByUrl.values.filter { candidate ->
                    candidate.url !in scheduledUrls &&
                        candidate.url !in loadedByUrl
                }

                for (candidate in candidatesToSchedule) {
                    if (activeLoads.size >= MAX_PARALLEL_ALTERNATIVE_DOWNLOADS) break

                    scheduledUrls += candidate.url
                    activeLoads[candidate.url] = async {
                        if (candidate.url == selectedSubtitleUrl) {
                            selected ?: selectedSubtitleDeferred.await()
                        } else {
                            loadSelectedSubtitle(
                                url = candidate.url,
                                headers = emptyMap(),
                                languageHint = candidate.language,
                                downloadSemaphore = alternativeDownloadSemaphore,
                                parseSemaphore = alternativeParseSemaphore,
                            )
                        }
                    }
                }
            }

            val timingFamilies = mutableListOf<CandidateTimingFamilyState>()
            val queuedPairs = mutableListOf<PairHypothesis>()
            val activePairJobs =
                linkedMapOf<Int, Deferred<CompletedPairEvaluation>>()
            val activePairPriorities = mutableMapOf<Int, Double>()
            var nextPairJobId = 0
            var evaluatedPairs = 0
            var peakPairWorkers = 0
            var bestFamily: CandidateTimingFamilyState? = null
            var bestMatch: TimelineRetimeMatch? = null

            val pairComparator =
                compareBy<PairHypothesis> {
                    // A family with exactly one usable attempt needs one more usable reference
                    // before the existing nonexceptional checkpoint can authorize stopping.
                    // Prioritize only that bounded continuation; never drop or cap other work.
                    if (
                        it.family.completedUsableAttempts in
                            1 until REFERENCE_SEARCH_CHECKPOINT
                    ) {
                        1
                    } else {
                        0
                    }
                }
                    .thenBy { it.schedulingScore }
                    .thenBy { it.rankedReference.cheapAffinity }
                    .thenBy { it.rankedReference.suitability }
                    .thenBy { if (it.preflightChampion) 1 else 0 }
                    .thenBy { -it.family.representative.index }
                    .thenBy { it.rankedReference.track.key }

            suspend fun admitLoadedCandidate(
                candidate: AutoSyncSubtitleCandidate,
                loaded: LoadedSubtitle,
            ) {
                loadedByUrl[candidate.url] = loaded
                val index = candidateOrder[candidate.url] ?: return
                val alternative = LoadedAlternative(
                    index = index,
                    candidate = candidate,
                    loaded = loaded,
                )

                val equivalent = timingFamilies.firstOrNull { family ->
                    constantTimelineShiftMs(
                        family.representative.loaded.cues,
                        loaded.cues,
                    ) != null
                }
                if (equivalent != null) {
                    equivalent.members += alternative
                    return
                }

                val candidateReferenceTracks =
                    if (forcedFallbackTracks.isNotEmpty() && isSparseTarget(loaded.cues, referenceTracks)) {
                        (forcedFallbackTracks + referenceTracks).distinctBy { it.key }
                    } else {
                        referenceTracks
                    }

                val initialRankedReferences = withContext(sources.cpuDispatcher) {
                    rankReferenceCandidates(
                        target = loaded.cues,
                        referenceTracks = candidateReferenceTracks,
                        preferredReferenceKey = null,
                    )
                }

                val targetActivity = withContext(sources.cpuDispatcher) {
                    AutoSyncTimelineRetimer.prepareUnitActivity(loaded.cues)
                }

                val preflightResult = if (targetActivity != null) {
                    withContext(sources.cpuDispatcher) {
                        preflightChecks.evaluate(
                            referenceTracks = initialRankedReferences.map { it.track },
                            target = loaded.cues,
                            referenceActivityCache = referenceActivityCache,
                            preparedTargetActivity = targetActivity,
                            earlyStopFastDelay = true,
                            maxUnmatchedReferences = MAX_UNMATCHED_PREFLIGHT_REFERENCES,
                            cancellationCheck = { pipelineContext.ensureActive() },
                        )
                    }
                } else {
                    AutoSyncDelayPreflight.Result(
                        best = null,
                        evidenceByReferenceKey = emptyMap(),
                    )
                }
                val preflight = preflightResult.best

                val rankedReferences = promotePreferredReference(
                    rankedReferences = initialRankedReferences,
                    preferredReferenceKey = preflight?.referenceKey,
                )

                val family = CandidateTimingFamilyState(
                    representative = alternative,
                    members = mutableListOf(alternative),
                    targetActivity = targetActivity,
                    preflight = preflight,
                    preflightEvidenceByReferenceKey =
                        preflightResult.evidenceByReferenceKey,
                    rankedReferences = rankedReferences,
                )
                timingFamilies += family

                rankedReferences.forEach { ranked ->
                    val isPreflightChampion =
                        preflight?.referenceKey == ranked.track.key
                    val evidence =
                        preflightResult.evidenceByReferenceKey[ranked.track.key]
                    val validatedHint = evidence?.validatedAlignment
                    queuedPairs += PairHypothesis(
                        family = family,
                        rankedReference = ranked,
                        preflightHint = validatedHint?.let { alignment ->
                            AutoSyncDelayPreflight.Match(
                                referenceKey = ranked.track.key,
                                alignment = alignment,
                            )
                        },
                        preflightEvidence = evidence?.search,
                        preflightChampion = isPreflightChampion,
                        schedulingScore = maxOf(
                            ranked.cheapAffinity,
                            validatedHint?.score ?: Double.NEGATIVE_INFINITY,
                        ),
                    )
                }

            }

            fun startPairJobs() {
                while (
                    activePairJobs.size < MAX_PARALLEL_ALTERNATIVE_MATCHES &&
                    queuedPairs.isNotEmpty()
                ) {
                    val hypothesis = queuedPairs.maxWithOrNull(pairComparator) ?: break
                    queuedPairs.remove(hypothesis)

                    val referenceKey = hypothesis.rankedReference.track.key
                    if (!hypothesis.family.startedReferenceKeys.add(referenceKey)) continue

                    val jobId = nextPairJobId++
                    activePairPriorities[jobId] = hypothesis.schedulingScore
                    activePairJobs[jobId] = async(sources.cpuDispatcher) {
                        val representative = hypothesis.family.representative
                        val evaluation = evaluatePair(
                            label =
                                "PAIR[${representative.index}/$referenceKey]",
                            url = representative.candidate.url,
                            target = representative.loaded.cues,
                            rankedReference = hypothesis.rankedReference,
                            referenceActivityCache = referenceActivityCache,
                            preflightHint = hypothesis.preflightHint,
                            preflightEvidence = hypothesis.preflightEvidence,
                            allowPrecomputedDelayFastPath = hypothesis.preflightHint != null,
                            preparedTargetActivity = hypothesis.family.targetActivity,
                        )
                        CompletedPairEvaluation(
                            hypothesis = hypothesis,
                            evaluation = evaluation,
                        )
                    }
                }
                peakPairWorkers = maxOf(peakPairWorkers, activePairJobs.size)
            }

            fun isBetterMatch(
                candidate: TimelineRetimeMatch,
                current: TimelineRetimeMatch?,
                sameTarget: Boolean,
            ): Boolean {
                if (current == null) return true
                if (candidate.timeline.confident != current.timeline.confident) {
                    return candidate.timeline.confident
                }
                if (sameTarget) {
                    preferTighterFitOnDisagreement(candidate.timeline, current.timeline)
                        ?.let { preferCandidate ->
                            return preferCandidate
                        }
                }
                val candidateQuality = directTimelineQualityScore(candidate)
                val currentQuality = directTimelineQualityScore(current)
                if (candidateQuality != currentQuality) {
                    return candidateQuality > currentQuality
                }
                return candidate.track.key < current.track.key
            }

            suspend fun evaluateForcedReferenceFallback():
                Pair<CandidateTimingFamilyState, TimelineRetimeMatch>? {
                if (forcedFallbackTracks.isEmpty() || timingFamilies.isEmpty()) return null

                var fallbackBestFamily: CandidateTimingFamilyState? = null
                var fallbackBestMatch: TimelineRetimeMatch? = null
                var fallbackPairs = 0

                for (family in timingFamilies) {
                    pipelineContext.ensureActive()
                    val target = family.representative.loaded.cues
                    val preflightResult =
                        if (family.targetActivity != null) {
                            withContext(sources.cpuDispatcher) {
                                preflightChecks.evaluate(
                                    referenceTracks = forcedFallbackTracks,
                                    target = target,
                                    referenceActivityCache = referenceActivityCache,
                                    preparedTargetActivity = family.targetActivity,
                                    cancellationCheck = { pipelineContext.ensureActive() },
                                )
                            }
                        } else {
                            AutoSyncDelayPreflight.Result(
                                best = null,
                                evidenceByReferenceKey = emptyMap(),
                            )
                        }
                    val preflight = preflightResult.best
                    val rankedReferences = withContext(sources.cpuDispatcher) {
                        rankReferenceCandidates(
                            target = target,
                            referenceTracks = forcedFallbackTracks,
                            preferredReferenceKey = preflight?.referenceKey,
                        )
                    }

                    for (ranked in rankedReferences) {
                        pipelineContext.ensureActive()
                        val referenceKey = ranked.track.key
                        val evidence = preflightResult.evidenceByReferenceKey[referenceKey]
                        val isPreflightChampion = preflight?.referenceKey == referenceKey
                        val evaluation = evaluatePair(
                            label =
                                "FORCED PAIR[${family.representative.index}/$referenceKey]",
                            url = family.representative.candidate.url,
                            target = target,
                            rankedReference = ranked,
                            referenceActivityCache = referenceActivityCache,
                            preflightHint = evidence?.validatedAlignment?.let { alignment ->
                                AutoSyncDelayPreflight.Match(
                                    referenceKey = referenceKey,
                                    alignment = alignment,
                                )
                            },
                            preflightEvidence = evidence?.search,
                            allowPrecomputedDelayFastPath = isPreflightChampion,
                            preparedTargetActivity = family.targetActivity,
                        )
                        fallbackPairs++

                        val match = evaluation.match
                        if (
                            match != null &&
                            match.timeline.confident &&
                            isBetterMatch(
                                match,
                                fallbackBestMatch,
                                sameTarget = family === fallbackBestFamily,
                            )
                        ) {
                            fallbackBestMatch = match
                            fallbackBestFamily = family
                        }
                    }
                }

                val family = fallbackBestFamily ?: return null
                val match = fallbackBestMatch ?: return null
                return family to match
            }

            // Early-stop rule only. Stopping here, or running out of work, both apply the best
            // match that passed the retimer's own confidence gates (bestMatch below). The
            // thorough (aggressive) checkpoint thresholds therefore make the search continue
            // longer before settling; they never reject a match passive mode would apply.
            fun canStopForFamily(
                family: CandidateTimingFamilyState,
                match: TimelineRetimeMatch,
            ): Boolean {
                if (isExceptionalMatch(match)) return true
                val requiredAttempts =
                    minOf(REFERENCE_SEARCH_CHECKPOINT, family.rankedReferences.size)
                if (family.completedUsableAttempts < requiredAttempts) {
                    return false
                }
                return isStrongCheckpointMatch(match, aggressiveMode) ||
                    isAsymmetricReferenceCheckpointMatch(
                        match,
                        targetCueCount = family.representative.loaded.cues.size,
                    )
            }

            fun hasEqualOrHigherPriorityOutstanding(
                family: CandidateTimingFamilyState,
            ): Boolean {
                val threshold = family.bestSchedulingScore
                if (!threshold.isFinite()) return true
                return queuedPairs.any { it.schedulingScore >= threshold } ||
                    activePairPriorities.values.any { it >= threshold }
            }

            fun recordCompletedPair(
                completed: CompletedPairEvaluation,
            ) {
                evaluatedPairs++

                val family = completed.hypothesis.family
                val pairMatch = completed.evaluation.match
                family.evaluatedPairs++
                if (
                    AutoSyncNoFitTracker.confirmsNoFit(
                        result = pairMatch?.timeline,
                        sampledReference = completed.hypothesis.rankedReference.track.sampled,
                    )
                ) {
                    family.noFitPairs++
                }
                if (pairMatch != null) {
                    family.completedUsableAttempts++
                    if (isBetterMatch(pairMatch, family.best, sameTarget = true)) {
                        family.best = pairMatch
                        family.bestSchedulingScore = completed.hypothesis.schedulingScore
                    }
                }

                val familyBest = family.best
                if (
                    familyBest != null &&
                    familyBest.timeline.confident &&
                    isBetterMatch(familyBest, bestMatch, sameTarget = family === bestFamily)
                ) {
                    bestMatch = familyBest
                    bestFamily = family
                }

                if (
                    !family.abandoned &&
                    familyBest?.timeline?.confident != true &&
                    AutoSyncNoFitTracker.isNoFit(pairMatch?.timeline)
                ) {
                    val referenceActivity = preflightChecks.preparedReferenceActivity(
                        completed.hypothesis.rankedReference.track,
                        referenceActivityCache,
                    )
                    if (referenceActivity != null && family.noFit.recordNoFit(referenceActivity)) {
                        family.abandoned = true
                        queuedPairs.removeAll { it.family === family }
                    }
                }
            }

            suspend fun drainCompletedPairs() {
                val completedIds = activePairJobs
                    .filterValues { it.isCompleted }
                    .keys
                    .toList()

                for (jobId in completedIds) {
                    val job = activePairJobs.remove(jobId) ?: continue
                    activePairPriorities.remove(jobId)
                    recordCompletedPair(job.await())
                }
            }

            fun findStopFamily(): CandidateTimingFamilyState? {
                val exceptional = timingFamilies.firstOrNull { family ->
                    family.best?.let(::isExceptionalMatch) == true
                }
                if (exceptional != null) return exceptional

                return timingFamilies
                    .asSequence()
                    .filter { family ->
                        val match = family.best ?: return@filter false
                        match.timeline.confident &&
                            canStopForFamily(family, match) &&
                            !hasEqualOrHigherPriorityOutstanding(family)
                    }
                    .maxByOrNull { it.bestSchedulingScore }
            }

            scheduleMoreLoads()
            startPairJobs()

            fun authoritativeStopFamily(): CandidateTimingFamilyState? =
                findStopFamily()

            var strongStop = false
            try {
                while (!strongStop) {
                    // Pair workers may finish while candidate preparation is running. Always
                    // consume those results before launching or admitting more speculative work.
                    drainCompletedPairs()
                    if (authoritativeStopFamily() != null) strongStop = true
                    if (strongStop) break

                    startPairJobs()
                    scheduleMoreLoads()

                    // Starting/refilling is cheap, but a worker may already have completed.
                    drainCompletedPairs()
                    if (authoritativeStopFamily() != null) strongStop = true
                    if (strongStop) break

                    if (
                        activeLoads.isEmpty() &&
                        activePairJobs.isEmpty() &&
                        queuedPairs.isEmpty()
                    ) {
                        refreshCandidatePool()
                        scheduleMoreLoads()
                        if (activeLoads.isEmpty()) break
                    }

                    val event = select<SchedulerEvent> {
                        activeLoads.forEach { (url, job) ->
                            job.onAwait { loaded ->
                                SchedulerEvent.CandidateLoaded(url, loaded)
                            }
                        }
                        activePairJobs.forEach { (jobId, job) ->
                            job.onAwait { completed ->
                                SchedulerEvent.PairEvaluated(jobId, completed)
                            }
                        }
                    }

                    when (event) {
                        is SchedulerEvent.CandidateLoaded -> {
                            activeLoads.remove(event.url)
                            val candidate = candidateByUrl[event.url]
                            scheduleMoreLoads()

                            // Do not let synchronous activity/preflight/ranking preparation hide
                            // a matcher result that already completed.
                            drainCompletedPairs()
                            if (authoritativeStopFamily() != null) strongStop = true
                            if (strongStop) continue

                            if (candidate != null && event.loaded != null) {
                                admitLoadedCandidate(candidate, event.loaded)
                            }

                            drainCompletedPairs()
                        }

                        is SchedulerEvent.PairEvaluated -> {
                            activePairJobs.remove(event.jobId)
                            activePairPriorities.remove(event.jobId)
                            recordCompletedPair(event.completed)
                            drainCompletedPairs()
                        }
                    }

                    if (authoritativeStopFamily() != null) strongStop = true
                }
            } finally {
                val pendingLoads =
                    activeLoads.filterValues { !it.isCompleted }
                val pendingPairs =
                    activePairJobs.values.filterNot { it.isCompleted }

                pendingLoads.values.forEach { it.cancel() }
                pendingPairs.forEach { it.cancel() }
            }

            var winningFamily = bestFamily
            var winningMatch = bestMatch
            if (
                (winningFamily == null || winningMatch == null || !winningMatch.timeline.confident) &&
                forcedFallbackTracks.isNotEmpty()
            ) {
                evaluateForcedReferenceFallback()?.let { fallback ->
                    winningFamily = fallback.first
                    winningMatch = fallback.second
                }
            }
            if (winningFamily == null || winningMatch == null || !winningMatch.timeline.confident) {
                // Only a selected subtitle that clearly fits none of the references it was tried
                // against is reported as out of sync; anything less certain stays inconclusive.
                val selectedFamily = timingFamilies.firstOrNull { family ->
                    family.members.any { it.candidate.url == selectedSubtitleUrl }
                }
                val confirmedNoFit = selectedFamily != null &&
                    AutoSyncNoFitTracker.isConfirmedNoFit(
                        evaluatedPairs = selectedFamily.evaluatedPairs,
                        noFitPairs = selectedFamily.noFitPairs,
                        rankedReferences = selectedFamily.rankedReferences.size,
                        abandoned = selectedFamily.abandoned,
                    )
                onAnalysisOutcome?.invoke(
                    if (confirmedNoFit) {
                        AutoSyncAnalysisOutcome.NO_FIT
                    } else {
                        AutoSyncAnalysisOutcome.INCONCLUSIVE
                    },
                )
                if (!selectedResolved) {
                    selectedSubtitleDeferred.cancel()
                }
                return@supervisorScope null
            }

            val resolvedWinningFamily = winningFamily
            val resolvedWinningMatch = winningMatch
            val winningMember =
                resolvedWinningFamily.members.minByOrNull { it.index }
                    ?: resolvedWinningFamily.representative
            val memberMatch =
                if (winningMember === resolvedWinningFamily.representative) {
                    resolvedWinningMatch
                } else {
                    reuseShiftEquivalentMatch(
                        match = resolvedWinningMatch,
                        representativeTarget =
                            resolvedWinningFamily.representative.loaded.cues,
                        target = winningMember.loaded.cues,
                    ) ?: resolvedWinningMatch
                }

            if (!selectedResolved) {
                selectedSubtitleDeferred.cancel()
            }

            return@supervisorScope AutoSyncResolvedTimeline(
                subtitleUrl = winningMember.candidate.url,
                subtitleHeaders = headersForCandidate(winningMember.candidate.url),
                subtitleBody = winningMember.loaded.rawBody,
                timeline = memberMatch.timeline,
            )
        }
        return result
    }

    private suspend fun evaluatePair(
        label: String,
        url: String,
        target: List<SubtitleSyncCue>,
        rankedReference: RankedReferenceCandidate,
        referenceActivityCache: MutableMap<String, AutoSyncTimelineRetimer.PreparedActivity?>,
        preflightHint: AutoSyncDelayPreflight.Match? = null,
        preflightEvidence: AutoSyncTimelineRetimer.DelayOnlySearchEvidence? = null,
        allowPrecomputedDelayFastPath: Boolean = false,
        preparedTargetActivity: AutoSyncTimelineRetimer.PreparedActivity? = null,
    ): PairEvaluation = withContext(sources.cpuDispatcher) {
        val evaluationContext = currentCoroutineContext()
        val targetActivity =
            preparedTargetActivity ?: AutoSyncTimelineRetimer.prepareUnitActivity(target)
        val track = rankedReference.track

        val preparedReference = if (track.sampled) {
            null
        } else {
            preflightChecks.preparedReferenceActivity(track, referenceActivityCache)
        }

        val timeline = buildTimelineRetimeResult(
            track = track,
            target = target,
            preparedReferenceActivity = preparedReference,
            preparedTargetActivity = targetActivity,
            delayOnlyHint =
                preflightHint
                    ?.takeIf { it.referenceKey == track.key }
                    ?.alignment,
            delayOnlyEvidence = preflightEvidence,
            allowPrecomputedDelayFastPath = allowPrecomputedDelayFastPath,
            cancellationCheck = { evaluationContext.ensureActive() },
        )
        if (timeline == null) {
            return@withContext PairEvaluation(match = null)
        }

        val match = TimelineRetimeMatch(track, timeline)

        PairEvaluation(match = match)
    }

    private suspend fun loadSelectedSubtitle(
        url: String,
        headers: Map<String, String>,
        rawBodyOverride: String? = null,
        languageHint: String? = null,
        downloadSemaphore: Semaphore? = null,
        parseSemaphore: Semaphore? = null,
    ): LoadedSubtitle? {
        val cacheKey = ParsedSubtitleCacheKey(url, stableHeaderIdentity(headers))
        if (rawBodyOverride == null) {
            parsedSubtitleCacheLock.withLock {
                parsedSubtitleCache[cacheKey]
            }?.let { cached ->
                return LoadedSubtitle(
                    cues = cached.cues,
                    rawBody = cached.rawBody,
                )
            }
        }

        val text = if (rawBodyOverride != null) {
            rawBodyOverride
        } else {
            try {
                if (downloadSemaphore != null) {
                    downloadSemaphore.withPermit {
                        downloadSubtitleTextWithSingle429Retry(url, headers, languageHint)
                    }
                } else {
                    downloadSubtitleTextWithSingle429Retry(url, headers, languageHint)
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                return null
            }
        }
        val cues = try {
            val parseAndNormalize: suspend () -> List<SubtitleSyncCue> = {
                withContext(sources.cpuDispatcher) {
                    val parseContext = currentCoroutineContext()
                    val parsed = AutoSyncSubtitleCueParser.parse(
                        text = text,
                        sourceUrl = url,
                        cancellationCheck = { parseContext.ensureActive() },
                    )
                    parseContext.ensureActive()
                    val normalized = AutoSyncTimelineRetimer.normalizeExternalTimeline(parsed)
                    AutoSyncSdhCueFilter.dialogueCues(normalized)
                }
            }
            if (parseSemaphore != null) {
                parseSemaphore.withPermit {
                    parseAndNormalize()
                }
            } else {
                parseAndNormalize()
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            return null
        }

        if (cues.size < MIN_SELECTED_CUES) {
            return null
        }

        val immutable = cues.toList()
        // A body supplied by the active sidecar is selection-owned and exact. Do not let a
        // URL/header-only cache substitute bytes from a mutable same-URL resource later.
        if (rawBodyOverride == null) {
            parsedSubtitleCacheLock.withLock {
                parsedSubtitleCache[cacheKey] = CachedParsedSubtitle(
                    cues = immutable,
                    rawBody = text,
                )
            }
        }
        return LoadedSubtitle(
            cues = immutable,
            rawBody = text,
        )
    }

    suspend fun downloadSubtitleBody(
        url: String,
        headers: Map<String, String>,
        languageHint: String? = null,
    ): String =
        downloadSubtitleTextWithSingle429Retry(
            url = url,
            headers = headers,
            languageHint = languageHint,
        )

    private suspend fun downloadSubtitleTextWithSingle429Retry(
        url: String,
        headers: Map<String, String>,
        languageHint: String?,
    ): String {
        val first = requestSubtitle(url, headers, languageHint)
        if (first.status == 429) {
            delay(HTTP_429_RETRY_DELAY_MS)
            return validatedSubtitleBody(requestSubtitle(url, headers, languageHint))
        }
        return validatedSubtitleBody(first)
    }

    private suspend fun requestSubtitle(
        url: String,
        headers: Map<String, String>,
        languageHint: String?,
    ): SubtitleDownload =
        withTimeoutOrNull(SUBTITLE_DOWNLOAD_TIMEOUT_MS) {
            sources.download(
                url = url,
                headers = mapOf("Accept" to "*/*") + headers,
                maxResponseBodyBytes = MAX_SUBTITLE_RESPONSE_BYTES,
                languageHint = languageHint,
            )
        } ?: error("subtitle request timed out after ${SUBTITLE_DOWNLOAD_TIMEOUT_MS}ms")

    private fun validatedSubtitleBody(
        response: SubtitleDownload,
    ): String {
        if (response.status !in 200..299) error("subtitle HTTP ${response.status}")
        if (response.body.endsWith("\n...[truncated]")) {
            error("subtitle response exceeded $MAX_SUBTITLE_RESPONSE_BYTES bytes")
        }
        if (response.body.isBlank()) error("empty subtitle response")
        return response.body
    }

    private suspend fun awaitNearCompleteLiveReferences(
        sourceKey: String,
        preferredLanguage: String?,
        target: List<SubtitleSyncCue>,
        waitMs: Long = LIVE_REFERENCE_WAIT_MS,
        allowSparseLiveReference: Boolean = false,
    ): ReferenceSelection {
        val targetSpan = referenceSpanMs(target).coerceAtLeast(1L)
        val started = sources.elapsedMs()
        var lastSignature = ""
        var forcedFallback: List<ReferenceProfile> = emptyList()
        var lowDensityFallback: List<ReferenceProfile> = emptyList()

        while (true) {
            currentCoroutineContext().ensureActive()
            val prepared = sources.candidateTracks(sourceKey, preferredLanguage)
                .map { track -> track.copy(cues = deduplicateReferenceCues(track.cues)) }

            val profiles = prepared.map(::buildReferenceProfile)
            val eligibleProfiles = profiles.filter { profile ->
                profile.fullDialogueCandidate &&
                    profile.cueCount >= MIN_LIVE_REFERENCE_CUES &&
                    profile.spanMs.toDouble() / targetSpan.toDouble() >= MIN_LIVE_REFERENCE_SPAN_RATIO
            }
            val ready = orderReferenceProfiles(
                eligibleProfiles.filter { profile -> profile.fullDialogue },
            )
            val sparseReady = if (allowSparseLiveReference) {
                orderReferenceProfiles(
                    prepared.asSequence()
                        .filter { track ->
                            track.cues.size >= MIN_SPARSE_LIVE_REFERENCE_CUES &&
                                referenceSpanMs(track.cues) >= MIN_SPARSE_LIVE_REFERENCE_SPAN_MS
                        }
                        .map { track -> buildReferenceProfile(track.copy(sampled = true)) }
                        .filter { profile -> profile.fullDialogue }
                        .toList(),
                )
            } else {
                emptyList()
            }
            lowDensityFallback = orderReferenceProfiles(
                profiles.filter { profile ->
                    profile.lowDensityDialogueCandidate &&
                        profile.spanMs.toDouble() / targetSpan.toDouble() >= MIN_LIVE_REFERENCE_SPAN_RATIO
                },
            )
            forcedFallback = orderReferenceProfiles(
                profiles.filter { profile ->
                    (profile.forcedCandidate || profile.unflaggedSparseCandidate) &&
                        profile.spanMs.toDouble() / targetSpan.toDouble() >= MIN_LIVE_REFERENCE_SPAN_RATIO
                },
            )

            val signature = prepared.joinToString("|") { track ->
                "${track.key}:g${track.generation}:${track.cues.size}:" +
                    "${track.cues.lastOrNull()?.startTimeMs ?: -1L}"
            }
            if (signature != lastSignature) {
                lastSignature = signature
            }

            if (ready.isNotEmpty()) {
                return ReferenceSelection(
                    primary = ready.map { it.track.copy(cues = it.track.cues.toList()) },
                    forcedFallback = forcedFallback.map {
                        it.track.copy(cues = it.track.cues.toList())
                    },
                )
            }

            if (sparseReady.isNotEmpty()) {
                return ReferenceSelection(
                    primary = sparseReady.map { it.track.copy(cues = it.track.cues.toList()) },
                )
            }

            val elapsedMs = sources.elapsedMs() - started
            if (elapsedMs >= waitMs) break
            delay(minOf(LIVE_REFERENCE_POLL_MS, waitMs - elapsedMs))
        }

        if (lowDensityFallback.isNotEmpty()) {
            val lowDensityKeys = lowDensityFallback.mapTo(hashSetOf()) { it.track.key }
            return ReferenceSelection(
                primary = lowDensityFallback.map { it.track.copy(cues = it.track.cues.toList()) },
                forcedFallback = forcedFallback
                    .filterNot { it.track.key in lowDensityKeys }
                    .map { it.track.copy(cues = it.track.cues.toList()) },
            )
        }

        if (forcedFallback.isNotEmpty()) {
            return ReferenceSelection(
                primary = forcedFallback.map { it.track.copy(cues = it.track.cues.toList()) },
            )
        }

        return ReferenceSelection()
    }

    private fun stableHeaderIdentity(
        headers: Map<String, String>,
    ): List<Pair<String, String>> =
        headers.entries
            .sortedBy { it.key.lowercase() }
            .map { (key, value) -> key.lowercase() to value }


    private data class ParsedSubtitleCacheKey(
        val url: String,
        val headers: List<Pair<String, String>>,
    )
    private data class LoadedSubtitle(
        val cues: List<SubtitleSyncCue>,
        val rawBody: String?,
    )

    private data class ReferenceSelection(
        val primary: List<ReferenceTrack> = emptyList(),
        val forcedFallback: List<ReferenceTrack> = emptyList(),
    )

    private data class PairEvaluation(
        val match: TimelineRetimeMatch?,
    )
    private data class CachedParsedSubtitle(
        val cues: List<SubtitleSyncCue>,
        val rawBody: String,
    )
    private data class LoadedAlternative(
        val index: Int,
        val candidate: AutoSyncSubtitleCandidate,
        val loaded: LoadedSubtitle,
    )
    private class CandidateTimingFamilyState(
        val representative: LoadedAlternative,
        val members: MutableList<LoadedAlternative>,
        val targetActivity: AutoSyncTimelineRetimer.PreparedActivity?,
        val preflight: AutoSyncDelayPreflight.Match?,
        val preflightEvidenceByReferenceKey: Map<String, AutoSyncDelayPreflight.Evidence>,
        val rankedReferences: List<RankedReferenceCandidate>,
        val startedReferenceKeys: MutableSet<String> = hashSetOf(),
        var completedUsableAttempts: Int = 0,
        var best: TimelineRetimeMatch? = null,
        var bestSchedulingScore: Double = Double.NEGATIVE_INFINITY,
        val noFit: AutoSyncNoFitTracker = AutoSyncNoFitTracker(),
        var abandoned: Boolean = false,
        var evaluatedPairs: Int = 0,
        /** Pairs that confirmed a no-fit ([AutoSyncNoFitTracker.confirmsNoFit]). */
        var noFitPairs: Int = 0,
    )
    private data class PairHypothesis(
        val family: CandidateTimingFamilyState,
        val rankedReference: RankedReferenceCandidate,
        val preflightHint: AutoSyncDelayPreflight.Match?,
        val preflightEvidence: AutoSyncTimelineRetimer.DelayOnlySearchEvidence?,
        val preflightChampion: Boolean,
        val schedulingScore: Double,
    )
    private data class CompletedPairEvaluation(
        val hypothesis: PairHypothesis,
        val evaluation: PairEvaluation,
    )
    private sealed class SchedulerEvent {
        data class CandidateLoaded(
            val url: String,
            val loaded: LoadedSubtitle?,
        ) : SchedulerEvent()

        data class PairEvaluated(
            val jobId: Int,
            val completed: CompletedPairEvaluation,
        ) : SchedulerEvent()
    }
}
