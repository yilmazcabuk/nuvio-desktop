package com.nuvio.app.features.audiosync

const val SPEECH_SAMPLE_RATE_HZ = 16_000
const val SPEECH_FRAME_SAMPLES = 512
const val SPEECH_FRAME_DURATION_US = SPEECH_FRAME_SAMPLES * 1_000_000L / SPEECH_SAMPLE_RATE_HZ
const val SPEECH_FRAME_DURATION_MS = SPEECH_FRAME_DURATION_US / 1_000.0

/** A stretch of the speech timeline: probabilities from [fromFrame] on, NaN where unknown. */
class SpeechSegment(val fromFrame: Int, val probabilities: FloatArray) {
    val toFrame: Int get() = fromFrame + probabilities.size

    val knownFrames: Int get() = probabilities.count { !it.isNaN() }
}
