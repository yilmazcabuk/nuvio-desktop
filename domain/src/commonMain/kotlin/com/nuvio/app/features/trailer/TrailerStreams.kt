package com.nuvio.app.features.trailer

data class StreamCandidate(
    val client: String,
    val priority: Int,
    val url: String,
    val score: Double,
    val bitrate: Long,
    val mimeType: String,
    val hasN: Boolean,
    val height: Int,
    val fps: Int,
    val ext: String,
    // Only meaningful for audio candidates: false means this format is an
    // alternate-language dub track, not the video's original/default audio.
    // Always true for video/progressive candidates, so it never affects them.
    val isDefaultAudioTrack: Boolean = true,
)

fun videoScore(height: Int, fps: Int, bitrate: Double): Double {
    return height * 1_000_000_000.0 + fps * 1_000_000.0 + bitrate
}

fun audioScore(bitrate: Double, audioSampleRate: Double): Double {
    return bitrate * 1_000_000.0 + audioSampleRate
}

fun sortCandidates(items: List<StreamCandidate>): List<StreamCandidate> {
    return items.sortedWith(
        compareBy<StreamCandidate> { if (it.isDefaultAudioTrack) 0 else 1 }
            .thenByDescending { it.score }
            .thenBy { if (it.hasN) 1 else 0 }
            .thenBy { containerPreference(it.ext) }
            .thenBy { it.priority },
    )
}

fun pickBestForClient(items: List<StreamCandidate>, clientKey: String): StreamCandidate? {
    val sameClient = items.filter { it.client == clientKey }
    if (sameClient.isNotEmpty()) {
        return sortCandidates(sameClient).firstOrNull()
    }
    return sortCandidates(items).firstOrNull()
}

private fun containerPreference(ext: String): Int {
    return when (ext.lowercase()) {
        "mp4", "m4a" -> 0
        "webm" -> 1
        else -> 2
    }
}
