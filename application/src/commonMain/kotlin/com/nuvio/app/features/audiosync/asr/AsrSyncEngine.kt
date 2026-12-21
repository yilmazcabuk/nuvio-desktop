package com.nuvio.app.features.audiosync.asr

import com.nuvio.app.features.audiosync.AudioSyncLock
import com.nuvio.app.features.audiosync.SileroVad
import com.nuvio.app.features.audiosync.SpeechTimeline
import com.nuvio.app.features.audiosync.SubtitleAudioAligner
import com.nuvio.app.features.audiosync.SubtitleSpeechTrack
import kotlin.concurrent.Volatile
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.runBlocking
import kotlin.math.abs

/** Speech recogniser returning (seconds from segment start, word) pairs. */
fun interface SpeechToText {
    fun transcribe(samples: FloatArray): List<Pair<Double, String>>
}

class SpeechRecognitionRuntime(
    val newLock: () -> AudioSyncLock,
    val nanoTime: () -> Long,
    val startWorker: (body: () -> Unit) -> Unit,
)

/**
 * Layer 2 of the audio sync: recognises English words in the dialogue and pins subtitles to them.
 *
 * Speech segments arrive from [SpeechSegmenter]s (look-ahead and live), are transcribed on one
 * low-priority worker, and every recognised word is kept for the whole stream, so switching
 * subtitles re-uses what was already heard. Each reference subtitle is matched against the words;
 * the first confident match is turned into a target mapping (through the timing bridge for
 * translated subtitles) and fine-tuned against the speech timeline.
 */
class AsrSyncEngine(
    private val runtime: SpeechRecognitionRuntime,
    private val timeline: SpeechTimeline,
    private val onLock: (AsrLock) -> Unit,
    private val log: (String) -> Unit = {},
    /** Runs on the worker thread before it starts (e.g. to lower its priority). */
    private val workerSetup: () -> Unit = {},
) {
    /** [spread]: sampled away from the playhead, recognised first (see [nextSegment]). */
    private class Segment(val startFrame: Int, val samples: FloatArray, val spread: Boolean) {
        val endFrame: Int get() = startFrame + samples.size / SileroVad.CHUNK_SAMPLES
    }

    private val lock = runtime.newLock()
    private val alignment = AsrAlignment(timeline, log)
    private val wakeups = Channel<Unit>(Channel.CONFLATED)

    @Volatile
    private var playheadFrame = 0

    /** Nearest upcoming speech first: that is what will be on screen soonest. */
    private val queue = ArrayList<Segment>()
    private var queuedSamples = 0L
    private var expectingUntilNanos = 0L
    private val covered = ArrayList<IntRange>()
    private val heard = ArrayList<HeardWord>()
    private var segmentCounter = 0

    /** Bumped when heard words are forgotten, so a recognition already running is discarded. */
    private var heardGeneration = 0L

    @Volatile
    private var target: SubtitleSpeechTrack? = null

    @Volatile
    private var references: List<ReferenceSubtitle> = emptyList()

    @Volatile
    private var stt: SpeechToText? = null

    @Volatile
    private var released = false
    private var workerStarted = false

    /** False while recognition cannot help (no recogniser, no usable reference, foreign audio). */
    @Volatile
    private var listening = true

    /** Heard words so far; exposed for diagnostics. */
    val heardWordCount: Int get() = lock.withLock { heard.size }

    /** Snapshot of every word heard so far, in time order. */
    fun heardWords(): List<HeardWord> = lock.withLock { heard.toList() }

    fun setRecognizer(recognizer: SpeechToText?) {
        stt = recognizer
        lock.withLock { wake() }
    }

    /**
     * Whether speech is worth keeping for recognition. Off, nothing is queued (queued speech is
     * dropped), so a stream that can never be recognised holds no audio; words already heard stay.
     */
    fun setListening(on: Boolean) {
        lock.withLock {
            if (listening == on) return@withLock
            listening = on
            if (!on) {
                queue.clear()
                queuedSamples = 0
            }
            wake()
        }
    }

    fun onPlayhead(positionMs: Long) {
        playheadFrame = (positionMs / SpeechTimeline.FRAME_DURATION_MS).toInt()
    }

    /**
     * Queues a speech segment for recognition. [spread] marks speech sampled across the film: words
     * from far-apart places pin a reference fastest, so it goes first.
     */
    fun offerSegment(startFrame: Int, samples: FloatArray, spread: Boolean = false) {
        val segment = Segment(startFrame, samples, spread)
        lock.withLock {
            if (released || !listening) return@withLock
            val range = segment.startFrame until segment.endFrame
            // The look-ahead and live paths can deliver the same stretch; skip what is mostly known.
            val overlap = covered.sumOf { overlap(it, range) } + queue.sumOf { overlap(it.startFrame until it.endFrame, range) }
            if (overlap * 2 > range.count()) return@withLock
            while (queuedSamples + samples.size > MAX_QUEUED_SAMPLES && queue.isNotEmpty()) {
                val dropped = queue.maxByOrNull(::segmentPriority) ?: break
                queue.remove(dropped)
                queuedSamples -= dropped.samples.size
            }
            queue.add(segment)
            queuedSamples += samples.size
            ensureWorker()
            wake()
        }
    }

    /** Starts matching for a new target subtitle; previously heard words are kept. */
    fun startSession(targetTrack: SubtitleSpeechTrack, referenceSubtitles: List<ReferenceSubtitle>) {
        lock.withLock {
            target = targetTrack
            references = referenceSubtitles
            expectingUntilNanos = 0L
            alignment.reset()
            wake()
        }
        evaluate()
    }

    /**
     * References for the current session are on their way and should arrive within [forMs]: until
     * then (or until called with 0), speech is recognised ahead of them. A download that fails
     * never arrives, hence the limit. Cleared by [startSession] and [stopSession].
     */
    fun expectReferences(forMs: Long) {
        lock.withLock {
            expectingUntilNanos = if (forMs > 0) runtime.nanoTime() + forMs * 1_000_000L else 0L
            wake()
        }
    }

    private fun expectingReferences(): Boolean = expectingUntilNanos != 0L && runtime.nanoTime() < expectingUntilNanos

    private fun wake() {
        wakeups.trySend(Unit)
    }

    /** Adds a reference that finished downloading after the session started. */
    fun addReference(reference: ReferenceSubtitle) {
        val added = lock.withLock {
            if (references.any { it.key == reference.key }) return@withLock false
            references = references + reference
            wake()
            true
        }
        if (added) evaluate()
    }

    fun stopSession() {
        lock.withLock {
            target = null
            references = emptyList()
            expectingUntilNanos = 0L
            alignment.reset()
            // Pending audio (up to ~30 MB) is only useful to a running session; free it now rather
            // than holding it until the next stream. Words already recognized are small and kept.
            queue.clear()
            queuedSamples = 0
        }
    }

    /** Another audio track: forget what was heard on the previous one, keeping any lock. */
    fun forgetHeard() {
        lock.withLock {
            queue.clear()
            queuedSamples = 0
            covered.clear()
            heard.clear()
            heardGeneration++
        }
    }

    /** New stream: forget everything that was heard. */
    fun clear() {
        lock.withLock {
            queue.clear()
            queuedSamples = 0
            covered.clear()
            heard.clear()
            heardGeneration++
            alignment.reset()
        }
    }

    fun release() {
        lock.withLock {
            released = true
            queue.clear()
            wake()
        }
    }

    private fun segmentPriority(segment: Segment): Long {
        if (segment.spread) return SPREAD_PRIORITY
        val distance = segment.startFrame - playheadFrame
        // Upcoming speech first (nearest first), then the most recent past speech.
        return if (distance >= -BEHIND_GRACE_FRAMES) distance.toLong() else 1_000_000L - distance
    }

    /**
     * The next segment to recognise. Sampled speech first, taking the place with the fewest
     * recognised segments around it, so words arrive from every sampled place early; then the
     * nearest upcoming speech. Call with [lock] held and the queue not empty.
     */
    private fun nextSegment(): Segment {
        val head = queue.minBy(::segmentPriority)
        if (!head.spread) {
            queue.remove(head)
            return head
        }
        val next = queue.filter { it.spread }.minWith(
            compareBy<Segment>({ segment -> covered.count { abs(it.first - segment.startFrame) <= SPREAD_RADIUS_FRAMES } })
                .thenBy { it.startFrame },
        )
        queue.remove(next)
        return next
    }

    private fun ensureWorker() {
        if (workerStarted) return
        workerStarted = true
        runtime.startWorker { runWorker() }
    }

    private fun runWorker() {
        runCatching(workerSetup)
        while (true) {
            var generation = 0L
            val next = lock.withLock {
                generation = heardGeneration
                if (released) return@withLock null
                // No reference to match words against: recognising is wasted work, unless one is
                // still downloading (a translated subtitle's English references). Words heard
                // meanwhile are kept and matched the moment one is added.
                if (queue.isEmpty() || stt == null || target == null ||
                    (references.isEmpty() && !expectingReferences())
                ) {
                    null
                } else {
                    nextSegment().also { queuedSamples -= it.samples.size } to stt!!
                }
            }
            if (next == null) {
                if (released) return
                runBlocking { wakeups.receive() }
                continue
            }
            val (segment, recognizer) = next
            // Once synced, keep listening just ahead of the playhead: a scene the release adds or
            // cuts shows up as a new offset there before it is on screen.
            if (alignment.locked && !segment.spread && !nearPlayhead(segment)) continue
            val words = try {
                recognizer.transcribe(segment.samples)
            } catch (error: Throwable) {
                log("recognition failed: ${error.message}")
                emptyList()
            }
            val startSec = segment.startFrame * SpeechTimeline.FRAME_DURATION_MS / 1_000.0
            lock.withLock {
                // Heard on a track or stream that has since been forgotten.
                if (heardGeneration != generation) return@withLock
                covered += segment.startFrame until segment.endFrame
                val id = segmentCounter++
                words.forEach { (offsetSec, text) -> heard += HeardWord(startSec + offsetSec, text, id) }
                heard.sortBy { it.timeSec }
            }
            evaluate()
        }
    }

    private fun nearPlayhead(segment: Segment): Boolean {
        val distance = segment.startFrame - playheadFrame
        return distance >= -BEHIND_GRACE_FRAMES && distance <= MAINTAIN_AHEAD_FRAMES
    }

    private fun evaluate() {
        val (words, refs, targetTrack) = lock.withLock {
            val current = target ?: return@withLock null
            Triple(heard.toList(), references, current)
        } ?: return
        val match = alignment.estimate(words, refs, targetTrack) ?: return
        if (!lock.withLock { target === targetTrack && alignment.accept(match.result) }) return
        log(match.diagnostic)
        onLock(match.result)
    }

    private fun overlap(a: IntRange, b: IntRange): Int =
        (minOf(a.last, b.last) - maxOf(a.first, b.first) + 1).coerceAtLeast(0)

    companion object {
        /** About 8 minutes of speech at 16 kHz. */
        private const val MAX_QUEUED_SAMPLES = 16_000L * 60 * 8
        private const val BEHIND_GRACE_FRAMES = 94 // 3 s
        private const val SPREAD_PRIORITY = -2_000_000L
        private const val SPREAD_RADIUS_FRAMES = 2_813 // 90 s

        /** After syncing, speech up to this far ahead of the playhead is still recognised (3 min). */
        private const val MAINTAIN_AHEAD_FRAMES = 5_625
    }
}
