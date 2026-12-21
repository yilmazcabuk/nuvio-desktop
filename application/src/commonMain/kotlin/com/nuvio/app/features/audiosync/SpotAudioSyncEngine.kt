@file:OptIn(kotlin.concurrent.atomics.ExperimentalAtomicApi::class)

package com.nuvio.app.features.audiosync

import com.nuvio.app.features.audiosync.SpotSyncRules.MAX_REFERENCES
import com.nuvio.app.features.audiosync.asr.SpeechRecognitionRuntime
import com.nuvio.app.features.audiosync.asr.AsrLock
import com.nuvio.app.features.audiosync.asr.AsrSyncEngine
import com.nuvio.app.features.audiosync.asr.ReferenceSubtitle
import com.nuvio.app.features.audiosync.asr.SpeechSegmenter
import com.nuvio.app.features.audiosync.asr.SpeechToText
import com.nuvio.app.features.audiosync.asr.SubtitleBridge
import kotlin.concurrent.Volatile
import kotlin.math.abs
import kotlin.concurrent.atomics.*
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class SpotSyncRuntime(
    val speech: SpeechRecognitionRuntime,
    val cpu: CoroutineDispatcher,
    val io: CoroutineDispatcher,
    val weights: () -> SileroVadWeights,
    val modelDownloaded: () -> Boolean,
    val iso3Language: (String, String) -> String?,
    val fallback: suspend (type: String, videoId: String) -> List<AudioSyncReference>,
)

class AudioSyncSpotRequest(
    val url: String,
    val headers: Map<String, String>,
    val spotsMs: List<Long>,
    val spotMs: Long,
    val targetBytes: Long,
    val maxBytes: Long,
    val minSpotMs: Long,
    val audioLanguage: String?,
)

class AudioSyncSpotResult(val sampled: Int, val bytes: Long, val failure: String?)

interface AudioSyncSpotSink {
    fun isCancelled(): Boolean

    fun onPcm(samples: FloatArray, count: Int, sampleRate: Int, timeUs: Long)

    fun onSpotEnd()
}

interface AudioSyncSpotReader {
    fun isUnmetered(): Boolean

    fun read(request: AudioSyncSpotRequest, sink: AudioSyncSpotSink): AudioSyncSpotResult
}

interface AudioSyncRecognizers {
    fun isModelReady(): Boolean

    fun acquire(): SpeechToText?

    fun release()
}

class SpotAudioSyncEngine(
    private val reader: AudioSyncSpotReader,
    private val recognizers: AudioSyncRecognizers?,
    private val log: (String) -> Unit,
    private val onStatus: (AudioSyncStatus) -> Unit,
    private val requestSwitch: (url: String) -> Unit = {},
    private val runtime: SpotSyncRuntime,
    private val downloadSubtitle: suspend (AudioSyncReference) -> String,
) {
    private class Session(
        val key: String,
        val track: SubtitleSpeechTrack,
        val dialogue: List<Triple<Long, Long, String>>,
    ) {
        val tracker = AudioSyncTracker(track)

        @Volatile
        var maintainedByRecognition = false
    }

    private enum class FallbackState { Idle, Loading, Done }

    private val scope = CoroutineScope(SupervisorJob() + runtime.cpu)
    private val serial = runtime.cpu.limitedParallelism(1)
    private val timeline = SpeechTimeline(runtime.speech.newLock())
    private val asr = AsrSyncEngine(runtime.speech, timeline = timeline, onLock = ::onAsrLock, log = log)
    private val sessionRequest = AtomicInt(0)
    private val alignRunning = AtomicBoolean(false)
    private val recognizerLoading = AtomicBoolean(false)
    private val spotSamplingStarted = AtomicBoolean(false)
    private val spotRestarts = AtomicInt(0)
    private val referenceLock = runtime.speech.newLock()
    private val parsedReferences = HashMap<String, List<Triple<Long, Long, String>>>()
    private val pendingReferences = HashMap<String, MutableList<(List<Triple<Long, Long, String>>) -> Unit>>()
    private val fallbackListeners = ArrayList<() -> Unit>()
    private val poolLock = runtime.speech.newLock()
    private val poolCandidatesRequested = HashSet<String>()
    private val poolReferencesRequested = HashSet<String>()
    private val switchedAway = HashSet<String>()
    private val poolVersion = AtomicLong(0L)

    @Volatile
    private var pool: SubtitleCandidatePool? = null
    private var poolSession: Session? = null

    @Volatile
    private var handover: SyncHandover? = null

    @Volatile
    private var session: Session? = null

    @Volatile
    private var model: SubtitleSyncModel? = null

    @Volatile
    private var estimated = false

    @Volatile
    private var released = false

    @Volatile
    private var sourceUrl: String? = null

    @Volatile
    private var sourceHeaders: Map<String, String> = emptyMap()

    @Volatile
    private var mediaDurationMs = 0L

    @Volatile
    private var playbackPositionMs = 0L

    @Volatile
    private var spotBytesUsed = 0L

    @Volatile
    private var spotDeclined = false

    @Volatile
    private var spotUnavailableReason: String? = null

    @Volatile
    private var candidates: List<AudioSyncReference> = emptyList()

    @Volatile
    private var fallbackCandidates: List<AudioSyncReference> = emptyList()

    @Volatile
    private var fallbackState = FallbackState.Idle

    @Volatile
    private var contentKey: String? = null

    @Volatile
    private var recognizer: SpeechToText? = null

    @Volatile
    private var recognizerFailed = false

    @Volatile
    private var recognizerUnavailable = false

    @Volatile
    private var noUsableReference = false

    private var lastAlignedSession: Session? = null
    private var lastAlignVersion = -1L
    private var lastPoolVersion = -1L
    private var lastAlignAtMs = 0L
    private var lastRecognizerRefreshAtMs = 0L

    @Volatile
    var enabled: Boolean = true
        set(value) {
            field = value
            if (!value) model = null
        }

    @Volatile
    var samplingMode: AudioSamplingMode = AudioSamplingMode.LOW
        set(value) {
            field = value
            if (value != AudioSamplingMode.OFF && spotDeclined) {
                spotDeclined = false
                spotSamplingStarted.store(false)
            }
        }

    @Volatile
    var audioLanguage: String? = null
        set(value) {
            val changed = SpotSyncRules.languageKey(value) != SpotSyncRules.languageKey(field)
            field = value
            if (changed) updateListening()
        }

    fun setSource(url: String, headers: Map<String, String>) {
        if (url == sourceUrl) return
        sourceUrl = url
        sourceHeaders = headers
        spotUnavailableReason = if (SpotSyncRules.isPlaylistUrl(url)) "not available for playlist streams" else null
        timeline.clear()
        asr.clear()
        stopPool()
        poolLock.withLock { switchedAway.clear() }
        handover = null
        spotSamplingStarted.store(false)
        spotBytesUsed = 0L
        spotRestarts.store(0)
        spotDeclined = false
        model = null
        estimated = false
    }

    fun currentModel(): SubtitleSyncModel? = model.takeIf { enabled && session != null }

    /** True when [currentModel] is confirmed rather than an early provisional estimate. */
    val isModelConfirmed: Boolean get() = enabled && session != null && model != null && !estimated

    fun setReferenceSubtitles(list: List<AudioSyncReference>) {
        candidates = list
        if (list.isNotEmpty()) prepareRecognizer()
        prefetchReferences()
        session?.let { current -> if (model == null || estimated) startPool(current) }
    }

    fun setContent(type: String?, videoId: String?) {
        val key = if (type.isNullOrBlank() || videoId.isNullOrBlank()) null else "$type|$videoId"
        if (key == contentKey) return
        contentKey = key
        fallbackCandidates = emptyList()
        fallbackState = FallbackState.Idle
        referenceLock.withLock { fallbackListeners.clear() }
        if (key != null && enabled) loadFallbackCandidates(key, type!!, videoId!!)
    }

    fun prepareRecognizer() {
        if (enabled && !released && !audioIsForeign() && recognizers?.isModelReady() == true) ensureRecognizer()
    }

    fun startSession(key: String, dialogue: List<Triple<Long, Long, String>>) {
        prepareRecognizer()
        val request = sessionRequest.incrementAndFetch()
        session = null
        stopPool()
        val handedOver = handover?.forSubtitle(key)
        handover = null
        model = null
        estimated = false
        scope.launch(serial) {
            val track = SubtitleSpeechTrack.fromCues(dialogue)
            if (sessionRequest.load() != request || released) return@launch
            if (track.size < MIN_TRACK_CUES) {
                log("subtitle $key has only ${track.size} dialogue cues; audio sync skipped")
                notify(AudioSyncStatus.Failed)
                return@launch
            }
            val started = Session(key, track, dialogue)
            session = started
            log("sync session started for $key with ${track.size} dialogue cues")
            if (!enabled) return@launch
            if (handedOver != null) {
                adoptHandover(started, handedOver)
                return@launch
            }
            notify(AudioSyncStatus.Listening)
            startRecognition(started)
            startPool(started)
        }
    }

    fun stopSession() {
        sessionRequest.incrementAndFetch()
        stopPool()
        asr.stopSession()
        session = null
        model = null
    }

    fun onPlaybackPosition(positionMs: Long, durationMs: Long) {
        playbackPositionMs = positionMs.coerceAtLeast(0L)
        if (durationMs > 0) {
            mediaDurationMs = durationMs
            pool?.mediaDurationMs = durationMs
        }
        asr.onPlayhead(playbackPositionMs)
        scheduleAlignment()
        maybeSampleSpots()
        val now = runtime.speech.nanoTime() / 1_000_000L
        if (now - lastRecognizerRefreshAtMs >= RECOGNIZER_REFRESH_MS) {
            lastRecognizerRefreshAtMs = now
            if (session != null && enabled && !released && recognizer == null &&
                runtime.modelDownloaded() && !audioIsForeign()
            ) {
                ensureRecognizer()
            }
        }
    }

    fun release() {
        released = true
        session = null
        stopPool()
        model = null
        asr.release()
        scope.cancel()
        if (recognizer != null) {
            recognizer = null
            recognizers?.release()
        }
    }

    private fun audioIsForeign(): Boolean = SpotSyncRules.audioIsForeign(audioLanguage)

    private fun updateListening() {
        asr.setListening(!recognizerUnavailable && !noUsableReference && !audioIsForeign())
    }

    private fun ensureRecognizer() {
        val source = recognizers ?: return
        if (recognizer != null || released || recognizerFailed) return
        if (!recognizerLoading.compareAndSet(false, true)) return
        scope.launch(runtime.cpu) {
            try {
                if (released || !enabled) return@launch
                recognizerUnavailable = false
                updateListening()
                if (!source.isModelReady()) {
                    log("speech model not downloaded; using speech detection only")
                    recognizerUnavailable = true
                    updateListening()
                    return@launch
                }
                val loaded = source.acquire()
                if (loaded == null) {
                    log("speech recognizer unavailable")
                    recognizerFailed = true
                    recognizerUnavailable = true
                    updateListening()
                    return@launch
                }
                if (released || !enabled) {
                    source.release()
                    return@launch
                }
                recognizer = loaded
                asr.setRecognizer(loaded)
                log("speech recognizer ready")
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Throwable) {
                log("speech recognizer unavailable: ${error.message}")
                recognizerFailed = true
                recognizerUnavailable = true
                updateListening()
            } finally {
                recognizerLoading.store(false)
            }
        }
    }

    private fun startRecognition(current: Session) {
        noUsableReference = false
        updateListening()
        if (!audioIsForeign()) ensureRecognizer()
        val english = SpotSyncRules.isEnglish(candidates.firstOrNull { it.url == current.key }?.language) ||
            SpotSyncRules.looksEnglish(current.dialogue)
        if (english) {
            asr.startSession(current.track, listOf(ReferenceSubtitle(current.key, current.dialogue, null, runtime.speech.newLock())))
            return
        }
        asr.startSession(current.track, emptyList())
        val references = englishCandidates().take(MAX_REFERENCES)
        if (references.isEmpty()) {
            if (fallbackState == FallbackState.Loading) {
                asr.expectReferences(REFERENCE_WAIT_MS)
                referenceLock.withLock {
                    fallbackListeners += { if (session === current) bridgeReferences(current) }
                }
                return
            }
            log("no English reference subtitle available; recognition idle")
            noUsableReference = true
            updateListening()
            return
        }
        bridgeReferences(current)
    }

    private fun bridgeReferences(current: Session) {
        val references = englishCandidates().take(MAX_REFERENCES)
        if (references.isEmpty()) {
            asr.expectReferences(0L)
            noUsableReference = true
            updateListening()
            return
        }
        val matched = AtomicInt(0)
        val finished = AtomicInt(0)
        asr.expectReferences(REFERENCE_WAIT_MS)
        for (candidate in references) {
            fetchReference(candidate) { dialogue ->
                if (session !== current) return@fetchReference
                val bridge = SubtitleBridge.align(current.track, SubtitleSpeechTrack.fromCues(dialogue))
                log("reference ${candidate.url}: bridge=$bridge")
                if (dialogue.isNotEmpty()) {
                    pool?.let { activePool ->
                        activePool.addReference(candidate.url, dialogue)
                        poolVersion.incrementAndFetch()
                    }
                }
                if (bridge != null) {
                    matched.incrementAndFetch()
                    asr.addReference(ReferenceSubtitle(candidate.url, dialogue, bridge, runtime.speech.newLock()))
                    if (noUsableReference) {
                        noUsableReference = false
                        updateListening()
                    }
                }
                if (finished.incrementAndFetch() == references.size && matched.load() == 0) {
                    asr.expectReferences(0L)
                    noUsableReference = true
                    updateListening()
                }
            }
        }
    }

    private fun englishCandidates(): List<AudioSyncReference> =
        SpotSyncRules.englishCandidates(candidates, fallbackCandidates)

    private fun prefetchReferences() {
        if (recognizers?.isModelReady() != true) return
        englishCandidates().take(MAX_REFERENCES).forEach { fetchReference(it, onReady = null) }
    }

    private fun fetchReference(
        candidate: AudioSyncReference,
        onReady: ((List<Triple<Long, Long, String>>) -> Unit)?,
    ) {
        val ready = referenceLock.withLock {
            parsedReferences[candidate.url]?.let { return@withLock it }
            val waiting = pendingReferences[candidate.url]
            if (waiting != null) {
                if (onReady != null) waiting += onReady
                return@withLock null
            }
            pendingReferences[candidate.url] = ArrayList<(List<Triple<Long, Long, String>>) -> Unit>().also { list ->
                if (onReady != null) list += onReady
            }
            scope.launch(runtime.io) {
                val dialogue = downloadDialogue(candidate)
                val listeners = referenceLock.withLock {
                    parsedReferences[candidate.url] = dialogue
                    pendingReferences.remove(candidate.url).orEmpty()
                }
                listeners.forEach { runCatching { it(dialogue) } }
            }
            null
        }
        if (ready != null) onReady?.invoke(ready)
    }

    private suspend fun downloadDialogue(candidate: AudioSyncReference): List<Triple<Long, Long, String>> {
        var attempt = 0
        while (true) {
            try {
                val body = downloadSubtitle(candidate)
                return dialogueOf(body, candidate.url)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                val throttled = error.message.orEmpty().contains("429")
                if (!throttled || ++attempt > DOWNLOAD_RETRIES || released) {
                    log("reference download failed for ${candidate.url}: ${error.message}")
                    return emptyList()
                }
                delay(DOWNLOAD_RETRY_DELAY_MS * attempt)
            }
        }
    }

    private fun loadFallbackCandidates(key: String, type: String, videoId: String) {
        fallbackState = FallbackState.Loading
        scope.launch(runtime.io) {
            val found = try {
                SpotSyncRules.englishFallback(runtime.fallback(type, videoId))
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                log("English reference lookup failed for $videoId: ${error.message}")
                emptyList()
            }
            if (contentKey != key) return@launch
            log("English reference lookup for $videoId found ${found.size}")
            fallbackCandidates = found
            fallbackState = FallbackState.Done
            prefetchReferences()
            session?.let { current -> if (model == null || estimated) startPool(current) }
            val listeners = referenceLock.withLock {
                fallbackListeners.toList().also { fallbackListeners.clear() }
            }
            listeners.forEach { runCatching(it) }
        }
    }

    private fun startPool(current: Session) {
        if (!enabled || released || session !== current) return
        if (poolLock.withLock { current.key in switchedAway }) return
        val alternatives = SpotSyncRules.alternatives(candidates, current.key, runtime.iso3Language)
        if (alternatives.isEmpty()) return
        val active = poolLock.withLock {
            if (poolSession !== current) {
                poolCandidatesRequested.clear()
                poolReferencesRequested.clear()
                poolSession = current
                pool = SubtitleCandidatePool(runtime.speech.newLock(), current.track, log).apply {
                    mediaDurationMs = this@SpotAudioSyncEngine.mediaDurationMs
                }
                log("testing ${alternatives.size} other same-language subtitles against the audio")
            }
            pool
        } ?: return
        for (alternative in alternatives) {
            val shouldFetch = poolLock.withLock { poolCandidatesRequested.add(alternative.url) }
            if (!shouldFetch) continue
            fetchReference(alternative) { dialogue ->
                if (pool === active && active.addCandidate(alternative.url, dialogue)) {
                    poolVersion.incrementAndFetch()
                }
            }
        }
        if (recognizers?.isModelReady() != true) return
        englishCandidates().take(MAX_REFERENCES).forEach { reference ->
            if (reference.url != current.key) {
                val shouldFetch = poolLock.withLock { poolReferencesRequested.add(reference.url) }
                if (shouldFetch) {
                    fetchReference(reference) { dialogue ->
                        if (pool === active && dialogue.isNotEmpty()) {
                            active.addReference(reference.url, dialogue)
                            poolVersion.incrementAndFetch()
                        }
                    }
                }
            }
        }
    }

    private fun stopPool() {
        poolLock.withLock {
            pool = null
            poolSession = null
            poolCandidatesRequested.clear()
            poolReferencesRequested.clear()
        }
    }

    private fun updatePool(current: Session) {
        val alternatives = pool ?: return
        if (session !== current || (model != null && !estimated)) return
        val winner = alternatives.update(timeline, asr.heardWords(), runtime.speech.nanoTime() / 1_000_000L) ?: return
        if (session !== current || !enabled || released) return
        if (winner.chosen) {
            stopPool()
            current.tracker.adopt(winner.model)
            model = winner.model
            estimated = false
            log("LOCK of the chosen subtitle through the recognised reference: ${winner.model}")
            notify(
                AudioSyncStatus.Synced(
                    offsetMs = winner.model.delayUsAt(playbackPositionMs * 1_000L) / 1_000L,
                    rateCorrected = winner.model.segments.first().scale != 1.0,
                ),
            )
            return
        }
        log("SWITCHING subtitle ${current.key} -> ${winner.key} via ${winner.method}: ${winner.model}")
        poolLock.withLock { switchedAway += current.key }
        stopPool()
        handover = SyncHandover(winner.key, winner.model, winner.method)
        try {
            requestSwitch(winner.key)
        } catch (_: Throwable) {
        }
    }

    private fun adoptHandover(current: Session, handedOver: SyncHandover) {
        current.tracker.adopt(handedOver.model)
        model = handedOver.model
        estimated = false
        log("adopted mapping of switched-to subtitle ${handedOver.model}")
        notify(
            AudioSyncStatus.Synced(
                offsetMs = handedOver.model.delayUsAt(playbackPositionMs * 1_000L) / 1_000L,
                rateCorrected = handedOver.model.segments.first().scale != 1.0,
            ),
        )
    }

    private fun scheduleAlignment() {
        val current = session ?: return
        if (!enabled || released) return
        val now = runtime.speech.nanoTime() / 1_000_000L
        val version = timeline.version
        val wordCount = asr.heardWords().size
        val currentPoolVersion = poolVersion.load()
        val activePool = pool?.takeIf { it.hasPendingWork(version, wordCount) }
        val interval = if (current.tracker.model == null) SEARCH_INTERVAL_MS else ALIGN_INTERVAL_MS
        val timelineDue = current !== lastAlignedSession || (version != lastAlignVersion && now - lastAlignAtMs >= interval)
        val poolDue = activePool != null && (
            (currentPoolVersion != lastPoolVersion && now - lastAlignAtMs >= SEARCH_INTERVAL_MS) ||
                now - lastAlignAtMs >= ALIGN_INTERVAL_MS
            )
        if (!timelineDue && !poolDue) return
        if (!alignRunning.compareAndSet(false, true)) return
        lastAlignedSession = current
        if (timelineDue) lastAlignVersion = version
        lastPoolVersion = currentPoolVersion
        lastAlignAtMs = now
        val position = playbackPositionMs
        scope.launch(serial) {
            try {
                align(current, position, runTracker = timelineDue)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Throwable) {
                log("alignment failed: ${error.message}")
            } finally {
                alignRunning.store(false)
            }
        }
    }

    private fun align(current: Session, positionMs: Long, runTracker: Boolean) {
        if (runTracker && !current.maintainedByRecognition) {
            val outcome = current.tracker.update(timeline, positionMs)
            if (session !== current) return
            when (outcome) {
                is AudioSyncTracker.Outcome.Provisional -> {
                    val first = model == null
                    model = outcome.model
                    estimated = true
                    log("provisional ${outcome.model}")
                    if (first) notify(AudioSyncStatus.Estimated(offsetMs = outcome.model.delayUsAt(positionMs * 1_000L) / 1_000L))
                }
                is AudioSyncTracker.Outcome.Retracted -> {
                    model = null
                    estimated = false
                    log("early estimate withdrawn")
                    notify(AudioSyncStatus.Withdrawn)
                }
                is AudioSyncTracker.Outcome.Locked -> {
                    stopPool()
                    model = outcome.model
                    estimated = false
                    log("LOCKED ${outcome.model}")
                    notify(
                        AudioSyncStatus.Synced(
                            offsetMs = outcome.model.delayUsAt(positionMs * 1_000L) / 1_000L,
                            rateCorrected = outcome.estimate.scale != 1.0,
                        ),
                    )
                }
                is AudioSyncTracker.Outcome.Refined -> {
                    model = outcome.model
                    log("refined ${outcome.model}")
                }
                is AudioSyncTracker.Outcome.Jumped -> {
                    model = outcome.model
                    log("jump detected ${outcome.model}")
                    notify(AudioSyncStatus.Adjusted(offsetMs = outcome.model.delayUsAt(positionMs * 1_000L) / 1_000L))
                }
                else -> Unit
            }
        }
        if (session !== current) return
        if (model == null || estimated) updatePool(current)
    }

    private fun onAsrLock(result: AsrLock) {
        val current = session ?: return
        if (!enabled || released) return
        if (!result.final && model != null && !estimated) return
        val adopted = SubtitleSyncModel(result.segments)
        val previous = model
        val wasFinal = current.maintainedByRecognition
        current.tracker.adopt(adopted)
        if (result.final) {
            stopPool()
            current.maintainedByRecognition = true
        }
        model = adopted
        estimated = !result.final
        val position = playbackPositionMs
        log("RECOGNITION LOCK $adopted via ${result.referenceKey} final=${result.final}")
        SpotSyncRules.recognitionStatus(previous, adopted, position, result.final, wasFinal, result.scale)?.let(::notify)
    }

    private fun maybeSampleSpots() {
        if (spotSamplingStarted.load()) return
        val url = sourceUrl ?: return
        val current = session ?: return
        if (!enabled || released || (model != null && !estimated)) return
        if (mediaDurationMs < MIN_SAMPLED_FILM_MS) return
        if (!spotSamplingStarted.compareAndSet(false, true)) return
        spotUnavailableReason?.let { reason ->
            log("audio sampling skipped: $reason")
            return
        }
        if (samplingMode == AudioSamplingMode.OFF) {
            log("audio sampling across the film is off")
            spotDeclined = true
            return
        }
        val headers = sourceHeaders
        scope.launch(runtime.io) { sampleSpots(url, headers, current) }
    }

    private fun sampleSpots(url: String, headers: Map<String, String>, current: Session) {
        val weights = runCatching { runtime.weights() }.getOrNull() ?: run {
            log("audio sampling skipped: speech detector weights unavailable")
            return
        }
        val unmetered = samplingMode == AudioSamplingMode.HIGH && reader.isUnmetered()
        val budget = SpotSyncRules.budget(samplingMode, unmetered, spotBytesUsed)
        if (budget == null) {
            log("audio sampling budget for this stream is spent")
            return
        }
        val analyzer = SpeechAnalyzer(SileroVad(weights), timeline)
        val segmenter = SpeechSegmenter(runtime.speech.newLock()) { startFrame, samples -> asr.offerSegment(startFrame, samples, spread = true) }
        analyzer.chunkListener = segmenter
        var planned = 0
        var sampled = 0
        try {
            val referenceTracks = referenceLock.withLock {
                englishCandidates().mapNotNull { parsedReferences[it.url]?.takeIf { cues -> cues.isNotEmpty() } }
            }.map(SubtitleSpeechTrack::fromCues)
            val tracks = listOf(current.track) + referenceTracks
            val coveredMs = timeline.segments(fromFrame = SpeechTimeline.frameForTimeUs(playbackPositionMs * 1_000L))
                .firstOrNull()?.let { (it.toFrame * SpeechTimeline.FRAME_DURATION_MS).toLong() } ?: 0L
            val notBeforeMs = if (playbackPositionMs < RESUME_THRESHOLD_MS) coveredMs + SPOT_MS else 0L
            val spots = DialogueSpotPlanner.plan(tracks, mediaDurationMs, budget.spotCount, SPOT_MS, notBeforeMs)
                .filterNot { spotMs ->
                    val from = SpeechTimeline.frameForTimeUs(spotMs * 1_000L)
                    val to = SpeechTimeline.frameForTimeUs((spotMs + SPOT_MS) * 1_000L)
                    timeline.knownFramesIn(from, to) * 2 >= to - from
                }
            planned = spots.size
            if (spots.isEmpty()) {
                log("audio sampling skipped: no suitable dialogue spots")
                return
            }
            log("sampling audio at ${spots.map { it / 1_000 }}s")
            val request = AudioSyncSpotRequest(
                url = url,
                headers = headers,
                spotsMs = spots,
                spotMs = SPOT_MS,
                targetBytes = budget.targetBytes,
                maxBytes = budget.maxBytes,
                minSpotMs = MIN_SPOT_AUDIO_MS,
                audioLanguage = audioLanguage,
            )
            val result = reader.read(
                request,
                object : AudioSyncSpotSink {
                    override fun isCancelled(): Boolean =
                        released || !enabled || sourceUrl != url || session == null || (model != null && !estimated)

                    override fun onPcm(samples: FloatArray, count: Int, sampleRate: Int, timeUs: Long) {
                        analyzer.accept(samples, count, sampleRate, timeUs)
                    }

                    override fun onSpotEnd() {
                        segmenter.flush()
                    }
                },
            )
            sampled = result.sampled
            spotBytesUsed += result.bytes
            log("sampled ${result.sampled} spots, ${result.bytes / 1_000_000} MB, failure=${result.failure}")
            segmenter.flush()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Throwable) {
            log("audio sampling failed: ${error.message}")
        }
        val cutShort = sampled < planned && session !== current && sourceUrl == url &&
            !released && enabled && (model == null || estimated)
        if (cutShort && spotRestarts.incrementAndFetch() <= MAX_SPOT_RESTARTS) {
            log("audio sampling cut short by a subtitle change ($sampled of $planned spots); resuming for the next subtitle")
            spotSamplingStarted.store(false)
        }
    }

    private fun notify(status: AudioSyncStatus) {
        try {
            onStatus(status)
        } catch (_: Throwable) {
        }
    }

    companion object {
        private const val MIN_TRACK_CUES = 20
        private const val ALIGN_INTERVAL_MS = 8_000L
        private const val SEARCH_INTERVAL_MS = 3_000L
        private const val RECOGNIZER_REFRESH_MS = 1_000L
        private const val REFERENCE_WAIT_MS = 30_000L
        private const val DOWNLOAD_RETRIES = 3
        private const val DOWNLOAD_RETRY_DELAY_MS = 1_500L
        private const val SPOT_MS = 30_000L
        private const val MAX_SPOT_RESTARTS = 2
        private const val MIN_SPOT_AUDIO_MS = 8_000L
        private const val MIN_SAMPLED_FILM_MS = 20 * 60_000L
        private const val RESUME_THRESHOLD_MS = 10 * 60_000L

        fun dialogueOf(body: String, url: String): List<Triple<Long, Long, String>> = SpotSyncRules.dialogueOf(body, url)
    }
}
