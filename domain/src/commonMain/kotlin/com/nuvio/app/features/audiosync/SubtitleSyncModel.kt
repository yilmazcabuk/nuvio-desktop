package com.nuvio.app.features.audiosync

import kotlin.math.roundToLong

/** Piecewise mapping media time = subtitle time * scale + shift, each piece starting at [fromMediaMs]. */
data class SubtitleSyncSegment(
    val fromMediaMs: Long,
    val scale: Double,
    val shiftMs: Double,
)

class SubtitleSyncModel(val segments: List<SubtitleSyncSegment>) {
    init {
        require(segments.isNotEmpty())
    }

    fun segmentAt(positionMs: Long): SubtitleSyncSegment =
        segments.lastOrNull { it.fromMediaMs <= positionMs } ?: segments.first()

    /** Delay that makes the subtitle renderer show subtitle time (position - delay) at [positionUs]. */
    fun delayUsAt(positionUs: Long): Long {
        val segment = segmentAt(positionUs / 1_000L)
        val subtitleTimeUs = (positionUs - segment.shiftMs * 1_000.0) / segment.scale
        return (positionUs - subtitleTimeUs).roundToLong()
    }

    /**
     * Where subtitle time [subtitleUs] plays on the media timeline: the first segment that places it
     * inside its own span, as [delayUsAt] would show it. Null for a line of a scene the release
     * cuts (no segment places it in its span), which [delayUsAt] never shows either.
     */
    fun mediaTimeUs(subtitleUs: Long): Long? {
        for (index in segments.indices) {
            val segment = segments[index]
            val mediaUs = (subtitleUs * segment.scale + segment.shiftMs * 1_000.0).roundToLong()
            val fromUs = if (index == 0) Long.MIN_VALUE else segment.fromMediaMs * 1_000L
            val untilUs = segments.getOrNull(index + 1)?.fromMediaMs?.times(1_000L) ?: Long.MAX_VALUE
            if (mediaUs in fromUs until untilUs) return mediaUs
        }
        return null
    }

    override fun toString(): String = segments.joinToString(prefix = "[", postfix = "]") {
        "from=${it.fromMediaMs}ms scale=${it.scale.toFixed(5)} shift=${it.shiftMs.roundToLong()}ms"
    }
}
