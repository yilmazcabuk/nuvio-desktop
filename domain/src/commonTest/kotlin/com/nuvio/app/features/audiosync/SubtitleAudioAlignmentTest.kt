package com.nuvio.app.features.audiosync

import kotlin.test.Test
import kotlin.test.assertEquals

class SubtitleAudioAlignmentTest {
    @Test
    fun recoversSpeechDelayForBothShortAndFullAlignmentSearches() {
        val track = SubtitleSpeechTrack.fromCues(List(95) { i ->
            val start = 15_000L + i * 2_000L + (i * 147L) % 850
            Triple(start, start + 580L + (i * 193L) % 560, "Dialogue")
        })
        val rendered = track.render(0, 7_000, scale = 1.0)
        val delayed = FloatArray(rendered.size) { if (it < 32) 0f else rendered[it - 32].toFloat() }
        for (limit in listOf(3_000.0, 10_000.0)) {
            val estimate = checkNotNull(
                SubtitleAudioAligner.estimate(
                    probabilities = delayed,
                    fromFrame = 0,
                    track = track,
                    scales = doubleArrayOf(1.0),
                    minShiftMs = -limit,
                    maxShiftMs = limit,
                    detectorBiasMs = 0.0,
                ),
            )
            assertEquals(1_024.0, estimate.shiftMs, absoluteTolerance = SPEECH_FRAME_DURATION_MS)
        }
    }

    @Test
    fun invalidAndNonDialogueCuesDoNotSkewTheTimeline() {
        val track = SubtitleSpeechTrack.fromCues(
            listOf(
                Triple(500L, 499L, "bad timing"),
                Triple(600L, 700L, "[door opens]"),
                Triple(100L, 400L, "Hello"),
                Triple(800L, 900L, ""),
            ),
        )
        assertEquals(listOf(100L, 800L), track.startsMs.toList())
    }
}
