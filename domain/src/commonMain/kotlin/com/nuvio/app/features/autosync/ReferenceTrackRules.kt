package com.nuvio.app.features.autosync

import com.nuvio.app.features.player.SubtitleSyncCue
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToLong

/**
 * Track selection and role flags, with the same values as Media3's `C` constants so flags read
 * from Media3 formats and from container indexes compare equally.
 */
object AutoSyncTrackFlags {
    const val SELECTION_FLAG_DEFAULT = 1
    const val SELECTION_FLAG_FORCED = 2
    const val ROLE_FLAG_COMMENTARY = 8
    const val ROLE_FLAG_SUBTITLE = 128
    const val ROLE_FLAG_DESCRIBES_VIDEO = 512
    const val ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND = 1024
    const val ROLE_FLAG_TRANSCRIBES_DIALOG = 4096
}

data class ReferenceTrack(
    val key: String,
    val language: String?,
    val cues: List<SubtitleSyncCue>,
    val label: String? = null,
    val selectionFlags: Int = 0,
    val roleFlags: Int = 0,
    val generation: Long = 0L,
    val estimatedEndStartsMs: Set<Long> = emptySet(),
    val sampled: Boolean = false,
)

private const val EXCEPTIONAL_MATCH_QUALITY = 0.95
private const val EXCEPTIONAL_MATCH_TARGET_COVERAGE = 0.99
private const val EXCEPTIONAL_MATCH_REFERENCE_COVERAGE = 0.97
private const val EXCEPTIONAL_MATCH_SIMPLE_RATIO = 0.98

private const val STRONG_CHECKPOINT_QUALITY = 0.92
private const val STRONG_CHECKPOINT_TARGET_COVERAGE = 0.98
private const val STRONG_CHECKPOINT_REFERENCE_COVERAGE = 0.90
private const val PASSIVE_CHECKPOINT_QUALITY = 0.88
private const val PASSIVE_CHECKPOINT_TARGET_COVERAGE = 0.96
private const val PASSIVE_CHECKPOINT_REFERENCE_COVERAGE = 0.85
private const val ASYMMETRIC_CHECKPOINT_QUALITY = 0.94
private const val ASYMMETRIC_CHECKPOINT_TARGET_COVERAGE = 0.995
private const val ASYMMETRIC_CHECKPOINT_REFERENCE_COVERAGE = 0.84
private const val ASYMMETRIC_CHECKPOINT_SIMPLE_RATIO = 0.97
private const val ASYMMETRIC_CHECKPOINT_MAX_GROUP_COST = 0.20
private const val ASYMMETRIC_CHECKPOINT_MIN_REFERENCE_RATIO = 1.15
private const val ASYMMETRIC_CHECKPOINT_MAX_TARGET_SKIP_RUN = 2

// Scheduling-only reference pre-ranker. It never accepts/rejects a match.
private const val CHEAP_REFERENCE_SAMPLE_CUES = 24
private const val CHEAP_TARGET_SAMPLE_CUES = 32
private const val CHEAP_REFERENCE_OFFSET_CANDIDATES = 4
private const val CHEAP_REFERENCE_MATCH_TOLERANCE_MS = 1_800L

private val cueWhitespaceRegex = Regex("\\s+")

const val MIN_FULL_DIALOGUE_CUES = 8
private const val MIN_FULL_DIALOGUE_CLASSIFICATION_SPAN_MS = 30_000L
private const val MIN_FULL_DIALOGUE_DENSITY_PER_MINUTE = 2.0
private const val MIN_LOW_DENSITY_DIALOGUE_CUES = 20
private const val MIN_LOW_DENSITY_DENSITY_PER_MINUTE = 0.4
private const val MIN_FULL_DIALOGUE_TEXT_RATIO = 0.45

fun constantTimelineShiftMs(
    representative: List<SubtitleSyncCue>,
    candidate: List<SubtitleSyncCue>,
): Long? {
    if (representative.size < 4 || representative.size != candidate.size) return null

    val shiftMs = candidate.first().startTimeMs - representative.first().startTimeMs
    for (index in representative.indices) {
        val left = representative[index]
        val right = candidate[index]
        if (
            right.startTimeMs - left.startTimeMs != shiftMs ||
            right.endTimeMs - left.endTimeMs != shiftMs
        ) {
            return null
        }
    }
    return shiftMs
}

fun reuseShiftEquivalentMatch(
    match: TimelineRetimeMatch,
    representativeTarget: List<SubtitleSyncCue>,
    target: List<SubtitleSyncCue>,
): TimelineRetimeMatch? {
    val shiftMs = constantTimelineShiftMs(representativeTarget, target)
        ?: return null
    val timeline = match.timeline
    if (timeline.cues.size != target.size) return null

    return match.copy(
        timeline = timeline.copy(
            cues = timeline.cues.mapIndexed { index, cue ->
                val targetCue = target[index]
                cue.copy(
                    originalStartTimeMs = targetCue.startTimeMs,
                    originalEndTimeMs = targetCue.endTimeMs,
                )
            },
            alignmentInterceptMs =
                timeline.alignmentInterceptMs -
                    timeline.alignmentScale * shiftMs.toDouble(),
        ),
    )
}

fun deduplicateReferenceTracks(
    referenceTracks: List<ReferenceTrack>,
): List<ReferenceTrack> {
    if (referenceTracks.size <= 1) return referenceTracks
    return groupEquivalentReferenceTimelines(referenceTracks)
        .mapNotNull { group ->
            group.members.minWithOrNull(
                compareBy<ReferenceTrack> { isSdhReferenceTrack(it) }
                    .thenBy { it.key },
            )
        }
}

fun promotePreferredReference(
    rankedReferences: List<RankedReferenceCandidate>,
    preferredReferenceKey: String?,
): List<RankedReferenceCandidate> {
    if (preferredReferenceKey == null || rankedReferences.size <= 1) return rankedReferences
    val idx = rankedReferences.indexOfFirst { it.track.key == preferredReferenceKey }
    if (idx <= 0) return rankedReferences
    val out = ArrayList<RankedReferenceCandidate>(rankedReferences.size)
    out += rankedReferences[idx]
    for (i in rankedReferences.indices) {
        if (i != idx) out += rankedReferences[i]
    }
    return out
}

fun rankReferenceCandidates(
    target: List<SubtitleSyncCue>,
    referenceTracks: List<ReferenceTrack>,
    preferredReferenceKey: String? = null,
): List<RankedReferenceCandidate> =
    referenceTracks
        .map { track ->
            RankedReferenceCandidate(
                track = track,
                cheapAffinity = cheapReferenceAffinity(track.cues, target),
                suitability = referenceSuitabilityScore(track, target),
            )
        }
        .sortedWith(
            compareByDescending<RankedReferenceCandidate> {
                if (it.track.key == preferredReferenceKey) 1 else 0
            }.thenByDescending { it.cheapAffinity }
                .thenByDescending { it.suitability }
                .thenBy { isSdhReferenceTrack(it.track) }
                .thenBy { it.track.key },
        )

private fun referenceCueRatio(
    track: ReferenceTrack,
    target: List<SubtitleSyncCue>,
): Double {
    if (track.cues.isEmpty() || target.isEmpty()) return 0.0
    val smaller = minOf(track.cues.size, target.size).toDouble()
    val larger = maxOf(track.cues.size, target.size).toDouble()
    return if (larger <= 0.0) 0.0 else smaller / larger
}

private fun referenceSuitabilityScore(
    track: ReferenceTrack,
    target: List<SubtitleSyncCue>,
): Double {
    if (track.cues.isEmpty() || target.isEmpty()) return 0.0
    val cueRatio = referenceCueRatio(track, target)
    val referenceSpan = referenceSpanMs(track.cues).coerceAtLeast(1L)
    val targetSpan = referenceSpanMs(target).coerceAtLeast(1L)
    val spanRatio =
        minOf(referenceSpan, targetSpan).toDouble() /
            maxOf(referenceSpan, targetSpan).toDouble()
    val nonSdhBonus = if (isSdhReferenceTrack(track)) 0.0 else 0.08
    return cueRatio * 0.60 + spanRatio * 0.32 + nonSdhBonus
}

private fun cheapReferenceAffinity(
    reference: List<SubtitleSyncCue>,
    target: List<SubtitleSyncCue>,
): Double {
    if (reference.size < 4 || target.size < 4) return 0.0

    val referenceSample = evenlySampleCueStarts(reference, CHEAP_REFERENCE_SAMPLE_CUES)
    val targetSample = evenlySampleCueStarts(target, CHEAP_TARGET_SAMPLE_CUES)
    if (referenceSample.isEmpty() || targetSample.isEmpty()) return 0.0

    val scales = DoubleArray(8)
    scales[0] = 1.0
    scales[1] = 25.0 / 23.976
    scales[2] = 23.976 / 25.0
    scales[3] = 25.0 / 24.0
    scales[4] = 24.0 / 25.0
    scales[5] = 24.0 / 23.976
    scales[6] = 23.976 / 24.0
    var scaleCount = 7

    val referenceSpan = reference.last().startTimeMs - reference.first().startTimeMs
    val targetSpan = target.last().startTimeMs - target.first().startTimeMs
    if (referenceSpan > 0L && targetSpan > 0L) {
        val observedScale = referenceSpan.toDouble() / targetSpan.toDouble()
        if (observedScale.isFinite() && observedScale in 0.94..1.06) {
            var distinct = true
            for (i in 0 until scaleCount) {
                if (abs(scales[i] - observedScale) < 0.00035) {
                    distinct = false
                    break
                }
            }
            if (distinct) scales[scaleCount++] = observedScale
        }
    }

    val offsets = LongArray(CHEAP_REFERENCE_OFFSET_CANDIDATES)
    val refSampleLast = referenceSample.lastIndex
    val tgtSampleLast = targetSample.lastIndex
    val tgtSampleSizeD = targetSample.size.toDouble()
    val refSize = reference.size
    var bestScore = 0.0

    for (sIdx in 0 until scaleCount) {
        val scale = scales[sIdx]
        var offsetCount = 0

        for (anchor in 0 until CHEAP_REFERENCE_OFFSET_CANDIDATES) {
            val referenceIndex =
                (anchor.toLong() * refSampleLast / (CHEAP_REFERENCE_OFFSET_CANDIDATES - 1)).toInt()
            val targetIndex =
                (anchor.toLong() * tgtSampleLast / (CHEAP_REFERENCE_OFFSET_CANDIDATES - 1)).toInt()
            val offset = referenceSample[referenceIndex] -
                (targetSample[targetIndex].toDouble() * scale).roundToLong()
            var dup = false
            for (k in 0 until offsetCount) {
                if (offsets[k] == offset) {
                    dup = true
                    break
                }
            }
            if (!dup) offsets[offsetCount++] = offset
        }

        for (oIdx in 0 until offsetCount) {
            val offsetMs = offsets[oIdx]
            var hits = 0
            var residualTotal = 0L

            for (tIdx in targetSample.indices) {
                val shiftedStart =
                    (targetSample[tIdx].toDouble() * scale).roundToLong() + offsetMs
                val insertion = lowerBoundCueStart(reference, shiftedStart)

                var nearest = Long.MAX_VALUE
                if (insertion < refSize) {
                    nearest = abs(reference[insertion].startTimeMs - shiftedStart)
                }
                if (insertion > 0) {
                    val leftDist = abs(reference[insertion - 1].startTimeMs - shiftedStart)
                    if (leftDist < nearest) nearest = leftDist
                }

                if (nearest <= CHEAP_REFERENCE_MATCH_TOLERANCE_MS) {
                    hits++
                    residualTotal += nearest
                }
            }

            if (hits == 0) continue
            val participation = hits.toDouble() / tgtSampleSizeD
            val meanResidual = residualTotal.toDouble() / hits.toDouble()
            val residualScore = exp(-meanResidual / 900.0)
            val score = participation * 0.80 + residualScore * 0.20
            if (score > bestScore) bestScore = score
        }
    }

    return bestScore.coerceIn(0.0, 1.0)
}

private fun evenlySampleCueStarts(
    cues: List<SubtitleSyncCue>,
    maxSamples: Int,
): LongArray {
    val count = cues.size
    if (count == 0) return LongArray(0)
    if (count <= maxSamples) {
        val out = LongArray(count)
        for (i in 0 until count) out[i] = cues[i].startTimeMs
        return out
    }
    if (maxSamples <= 1) return longArrayOf(cues[0].startTimeMs)

    val temp = LongArray(maxSamples)
    var outSize = 0
    val lastIndex = count - 1
    val denom = maxSamples - 1
    for (sampleIndex in 0 until maxSamples) {
        val start = cues[(sampleIndex.toLong() * lastIndex / denom).toInt()].startTimeMs
        if (outSize == 0 || temp[outSize - 1] != start) {
            var dup = false
            for (k in 0 until outSize) {
                if (temp[k] == start) {
                    dup = true
                    break
                }
            }
            if (!dup) temp[outSize++] = start
        }
    }
    return if (outSize == maxSamples) temp else temp.copyOf(outSize)
}

private fun lowerBoundCueStart(
    cues: List<SubtitleSyncCue>,
    timeMs: Long,
): Int {
    var low = 0
    var high = cues.size
    while (low < high) {
        val middle = (low + high) ushr 1
        if (cues[middle].startTimeMs < timeMs) low = middle + 1 else high = middle
    }
    return low
}

private fun groupEquivalentReferenceTimelines(
    referenceTracks: List<ReferenceTrack>,
): List<ReferenceTimingGroup> {
    val buckets = linkedMapOf<ReferenceTimingFingerprint, MutableList<ReferenceTimingGroup>>()
    referenceTracks.forEach { track ->
        val fingerprint = referenceTimingFingerprint(track.cues)
        val bucket = buckets.getOrPut(fingerprint) { mutableListOf() }
        val exactGroup = bucket.firstOrNull { group ->
            sameReferenceTiming(group.members.first().cues, track.cues)
        }
        if (exactGroup != null) exactGroup.members += track
        else bucket += ReferenceTimingGroup(mutableListOf(track))
    }
    return buckets.values.flatten()
}

private fun referenceTimingFingerprint(cues: List<SubtitleSyncCue>): ReferenceTimingFingerprint {
    var timingHash = 1_125_899_906_842_597L
    for (cue in cues) {
        timingHash = timingHash * 31L + cue.startTimeMs
        timingHash = timingHash * 31L + cue.endTimeMs
    }
    return ReferenceTimingFingerprint(
        cueCount = cues.size,
        firstStartMs = cues.firstOrNull()?.startTimeMs ?: -1L,
        lastStartMs = cues.lastOrNull()?.startTimeMs ?: -1L,
        timingHash = timingHash,
    )
}

private fun sameReferenceTiming(
    left: List<SubtitleSyncCue>,
    right: List<SubtitleSyncCue>,
): Boolean {
    if (left.size != right.size) return false
    return left.indices.all { index ->
        left[index].startTimeMs == right[index].startTimeMs &&
            left[index].endTimeMs == right[index].endTimeMs
    }
}

fun buildReferenceProfile(track: ReferenceTrack): ReferenceProfile {
    val cueCount = track.cues.size
    val spanMs = referenceSpanMs(track.cues)
    val density = if (spanMs <= 0L) 0.0 else cueCount * 60_000.0 / spanMs

    var textCueCount = 0
    var dialogueCueCount = 0
    if (track.generation >= 0L) {
        for (cue in track.cues) {
            if (cue.text.isBlank()) continue
            textCueCount++
            if (isDialogueLikeReferenceCue(cue)) dialogueCueCount++
        }
    }
    val dialogueRatio =
        if (textCueCount == 0) 0.5 else dialogueCueCount.toDouble() / textCueCount

    val baseEligible =
        cueCount >= MIN_FULL_DIALOGUE_CUES &&
            spanMs >= MIN_FULL_DIALOGUE_CLASSIFICATION_SPAN_MS &&
            !isCommentaryReferenceTrack(track) &&
            !isDescriptiveReferenceTrack(track) &&
            (textCueCount < 4 || dialogueRatio >= MIN_FULL_DIALOGUE_TEXT_RATIO)
    val isForced = isForcedReferenceTrack(track)
    val fullDialogueCandidate =
        baseEligible &&
            (track.sampled || density >= MIN_FULL_DIALOGUE_DENSITY_PER_MINUTE)
    val fullDialogue =
        fullDialogueCandidate && !isForced
    val forcedCandidate =
        baseEligible && isForced
    val lowDensityDialogueCandidate =
        baseEligible &&
            !isForced &&
            !fullDialogue &&
            cueCount >= MIN_LOW_DENSITY_DIALOGUE_CUES &&
            density >= MIN_LOW_DENSITY_DENSITY_PER_MINUTE
    val unflaggedSparseCandidate =
        baseEligible &&
            !isForced &&
            !fullDialogue

    val dialogueRoleBonus =
        if ((track.roleFlags and AutoSyncTrackFlags.ROLE_FLAG_TRANSCRIBES_DIALOG) != 0) 8.0 else 0.0
    val subtitleRoleBonus =
        if ((track.roleFlags and AutoSyncTrackFlags.ROLE_FLAG_SUBTITLE) != 0) 4.0 else 0.0
    val sdhPenalty = if (isSdhReferenceTrack(track)) 5.0 else 0.0
    val rankingScore =
        cueCount * 2.0 +
            density.coerceAtMost(20.0) * 1.5 +
            dialogueRatio * 20.0 +
            dialogueRoleBonus +
            subtitleRoleBonus -
            sdhPenalty

    return ReferenceProfile(
        track = track,
        cueCount = cueCount,
        spanMs = spanMs,
        densityPerMinute = density,
        fullDialogueCandidate = fullDialogueCandidate,
        fullDialogue = fullDialogue,
        forcedCandidate = forcedCandidate,
        lowDensityDialogueCandidate = lowDensityDialogueCandidate,
        unflaggedSparseCandidate = unflaggedSparseCandidate,
        rankingScore = rankingScore,
    )
}

fun isSparseTarget(
    target: List<SubtitleSyncCue>,
    referenceTracks: List<ReferenceTrack>,
): Boolean {
    if (target.size < MIN_FULL_DIALOGUE_CUES) return false
    val spanMs = referenceSpanMs(target)
    if (spanMs >= 60_000L) {
        val density = target.size * 60_000.0 / spanMs.toDouble()
        if (density < MIN_FULL_DIALOGUE_DENSITY_PER_MINUTE) return true
    }
    if (referenceTracks.isEmpty()) return false
    val sizes = IntArray(referenceTracks.size) { referenceTracks[it].cues.size }
    sizes.sort()
    val medianRefSize = sizes[sizes.size / 2]
    return medianRefSize >= target.size * 3
}

fun orderReferenceProfiles(profiles: List<ReferenceProfile>): List<ReferenceProfile> =
    profiles.sortedWith(
        compareByDescending<ReferenceProfile> { it.fullDialogue }
            .thenByDescending { it.rankingScore }
            .thenBy { isSdhReferenceTrack(it.track) }
            .thenBy { it.track.key },
    )

private fun isForcedReferenceTrack(track: ReferenceTrack): Boolean {
    if ((track.selectionFlags and AutoSyncTrackFlags.SELECTION_FLAG_FORCED) != 0) return true
    val label = track.label.orEmpty().lowercase()
    return label.contains("forced") ||
        label.contains("foreign only") ||
        label.contains("signs only") ||
        label.contains("songs only")
}

private fun isCommentaryReferenceTrack(track: ReferenceTrack): Boolean {
    if ((track.roleFlags and AutoSyncTrackFlags.ROLE_FLAG_COMMENTARY) != 0) return true
    return track.label.orEmpty().contains("commentary", ignoreCase = true)
}

private fun isDescriptiveReferenceTrack(track: ReferenceTrack): Boolean {
    if ((track.roleFlags and AutoSyncTrackFlags.ROLE_FLAG_DESCRIBES_VIDEO) != 0) return true
    val label = track.label.orEmpty().lowercase()
    return label.contains("audio description") || label.contains("descriptive subtitle")
}

fun isSdhReferenceTrack(track: ReferenceTrack): Boolean {
    if ((track.roleFlags and AutoSyncTrackFlags.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND) != 0) return true
    val label = track.label.orEmpty().lowercase()
    return label.contains("sdh") ||
        label.contains("shd") ||
        label.contains("hoh") ||
        label.contains("hearing impaired") ||
        label.contains("hearing-impaired") ||
        label.contains("closed caption")
}

private fun isDialogueLikeReferenceCue(cue: SubtitleSyncCue): Boolean {
    val text = normalizedCueText(cue.text)
    if (text.isBlank()) return false
    val parentheticalOnly =
        (text.startsWith("(") && text.endsWith(")")) ||
            (text.startsWith("[") && text.endsWith("]"))
    return !parentheticalOnly && text.any { it.isLetterOrDigit() }
}

fun deduplicateReferenceCues(cues: List<SubtitleSyncCue>): List<SubtitleSyncCue> {
    if (cues.size < 2) return cues
    val sorted = cues.sortedBy { it.startTimeMs }
    val out = ArrayList<SubtitleSyncCue>(sorted.size)
    for (cue in sorted) {
        val previous = out.lastOrNull()
        if (
            previous != null &&
            abs(previous.startTimeMs - cue.startTimeMs) <= 125L &&
            (
                previous.text.isBlank() ||
                    cue.text.isBlank() ||
                    normalizedCueText(previous.text) == normalizedCueText(cue.text)
                )
        ) {
            if (previous.text.isBlank() && cue.text.isNotBlank()) out[out.lastIndex] = cue
        } else {
            out += cue
        }
    }
    return out
}

private fun normalizedCueText(text: String): String =
    text.replace('\r', ' ')
        .replace('\n', ' ')
        .replace(cueWhitespaceRegex, " ")
        .trim()
        .lowercase()

fun referenceSpanMs(cues: List<SubtitleSyncCue>): Long =
    if (cues.size < 2) 0L else cues.last().endTimeMs - cues.first().startTimeMs

fun directTimelineQualityScore(match: TimelineRetimeMatch): Double {
    val result = match.timeline
    val costScore = 1.0 / (1.0 + result.averageGroupCost.coerceAtLeast(0.0))
    val skipPenalty = result.longestTargetSkipRun.coerceAtMost(20) * 0.004
    val sdhPenalty = if (isSdhReferenceTrack(match.track)) 0.010 else 0.0
    return result.targetCoverage * 0.42 +
        result.referenceCoverage * 0.15 +
        costScore * 0.23 +
        result.simpleGroupRatio * 0.20 -
        skipPenalty -
        sdhPenalty
}

fun isExceptionalMatch(match: TimelineRetimeMatch): Boolean {
    val result = match.timeline
    return result.confident &&
        directTimelineQualityScore(match) >= EXCEPTIONAL_MATCH_QUALITY &&
        result.targetCoverage >= EXCEPTIONAL_MATCH_TARGET_COVERAGE &&
        result.referenceCoverage >= EXCEPTIONAL_MATCH_REFERENCE_COVERAGE &&
        result.simpleGroupRatio >= EXCEPTIONAL_MATCH_SIMPLE_RATIO
}

fun isStrongCheckpointMatch(
    match: TimelineRetimeMatch,
    aggressiveMode: Boolean,
): Boolean {
    val result = match.timeline
    val qualityThreshold =
        if (aggressiveMode) STRONG_CHECKPOINT_QUALITY else PASSIVE_CHECKPOINT_QUALITY
    val targetCoverageThreshold =
        if (aggressiveMode) {
            STRONG_CHECKPOINT_TARGET_COVERAGE
        } else {
            PASSIVE_CHECKPOINT_TARGET_COVERAGE
        }
    val referenceCoverageThreshold =
        if (aggressiveMode) {
            STRONG_CHECKPOINT_REFERENCE_COVERAGE
        } else {
            PASSIVE_CHECKPOINT_REFERENCE_COVERAGE
        }

    return result.confident &&
        directTimelineQualityScore(match) >= qualityThreshold &&
        result.targetCoverage >= targetCoverageThreshold &&
        result.referenceCoverage >= referenceCoverageThreshold
}

fun isAsymmetricReferenceCheckpointMatch(
    match: TimelineRetimeMatch,
    targetCueCount: Int,
): Boolean {
    if (targetCueCount <= 0) return false
    val result = match.timeline
    val referenceRatio = match.track.cues.size.toDouble() / targetCueCount.toDouble()

    return result.confident &&
        referenceRatio >= ASYMMETRIC_CHECKPOINT_MIN_REFERENCE_RATIO &&
        directTimelineQualityScore(match) >= ASYMMETRIC_CHECKPOINT_QUALITY &&
        result.targetCoverage >= ASYMMETRIC_CHECKPOINT_TARGET_COVERAGE &&
        result.referenceCoverage >= ASYMMETRIC_CHECKPOINT_REFERENCE_COVERAGE &&
        result.averageGroupCost <= ASYMMETRIC_CHECKPOINT_MAX_GROUP_COST &&
        result.simpleGroupRatio >= ASYMMETRIC_CHECKPOINT_SIMPLE_RATIO &&
        result.longestTargetSkipRun <= ASYMMETRIC_CHECKPOINT_MAX_TARGET_SKIP_RUN
}

fun buildTimelineRetimeResult(
    track: ReferenceTrack,
    target: List<SubtitleSyncCue>,
    preparedReferenceActivity: AutoSyncTimelineRetimer.PreparedActivity?,
    preparedTargetActivity: AutoSyncTimelineRetimer.PreparedActivity?,
    delayOnlyHint: AutoSyncDelayOnlyAlignment? = null,
    delayOnlyEvidence: AutoSyncTimelineRetimer.DelayOnlySearchEvidence? = null,
    allowPrecomputedDelayFastPath: Boolean = true,
    cancellationCheck: (() -> Unit)? = null,
): AutoSyncTimelineRetimeResult? {
    if (track.sampled) {
        val alignment = AutoSyncSampledReferenceAligner.findDelay(
            reference = track.cues,
            target = target,
        ) ?: return null
        return AutoSyncTimelineRetimer.buildDelayOnlyTimeline(target, alignment).copy(
            alignmentSource = "sampled-delay",
            referenceCoverage = alignment.score,
        )
    }

    val relaxDelayMargin = AutoSyncTimelineRetimer.shouldRelaxDelayOnlyMargin(
        sdhReference = isSdhReferenceTrack(track),
        referenceSize = track.cues.size,
        targetSize = target.size,
    )

    return AutoSyncTimelineRetimer.retime(
        reference = track.cues,
        target = target,
        coarseScale = 1.0,
        coarseInterceptMs = 0.0,
        discoverAlignment = true,
        allowAmbiguousDelayOnlyMargin = relaxDelayMargin,
        referenceEstimatedEndStartsMs = track.estimatedEndStartsMs,
        preparedReferenceActivity = preparedReferenceActivity,
        preparedTargetActivity = preparedTargetActivity,
        precomputedDelayOnly = delayOnlyHint,
        precomputedDelayOnlyEvidence = delayOnlyEvidence,
        allowPrecomputedDelayFastPath = allowPrecomputedDelayFastPath,
        cancellationCheck = cancellationCheck,
    )
}

private data class ReferenceTimingFingerprint(
    val cueCount: Int,
    val firstStartMs: Long,
    val lastStartMs: Long,
    val timingHash: Long,
)
private data class ReferenceTimingGroup(val members: MutableList<ReferenceTrack>)

data class ReferenceProfile(
    val track: ReferenceTrack,
    val cueCount: Int,
    val spanMs: Long,
    val densityPerMinute: Double,
    val fullDialogueCandidate: Boolean,
    val fullDialogue: Boolean,
    val forcedCandidate: Boolean,
    val lowDensityDialogueCandidate: Boolean,
    val unflaggedSparseCandidate: Boolean,
    val rankingScore: Double,
)
data class RankedReferenceCandidate(
    val track: ReferenceTrack,
    val cheapAffinity: Double,
    val suitability: Double,
)

data class TimelineRetimeMatch(
    val track: ReferenceTrack,
    val timeline: AutoSyncTimelineRetimeResult,
)
