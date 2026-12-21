package com.nuvio.app.features.trailer

data class ManifestBestVariant(
    val url: String,
    val width: Int,
    val height: Int,
    val bandwidth: Long,
) {
    fun betterThan(other: ManifestBestVariant?): Boolean = other == null ||
        height > other.height ||
        (height == other.height && bandwidth > other.bandwidth) ||
        (height == other.height && bandwidth == other.bandwidth && width > other.width)
}

data class TrailerTrack(
    val url: String,
    val mimeType: String,
    val height: Int? = null,
    val quality: String? = null,
    val fps: Int = 0,
    val bitrate: Double = 0.0,
    val sampleRate: Double = 0.0,
    val hasN: Boolean = false,
    val defaultAudio: Boolean = true,
) {
    fun candidate(client: String, priority: Int, adaptive: Boolean): StreamCandidate? {
        val video = mimeType.contains("video/") || (!adaptive && mimeType.isBlank())
        if (!video && !(adaptive && mimeType.contains("audio/"))) return null
        val lines = if (video) height ?: parseQualityLabel(quality) ?: 0 else 0
        val extension = when {
            mimeType.contains("webm") -> "webm"
            video -> "mp4"
            else -> "m4a"
        }
        return StreamCandidate(
            client = client, priority = priority, url = url,
            score = if (video) videoScore(lines, fps, bitrate) else audioScore(bitrate, sampleRate),
            bitrate = bitrate.toLong(), mimeType = mimeType, hasN = hasN,
            height = lines, fps = if (video) fps else 0, ext = extension,
            isDefaultAudioTrack = video || defaultAudio,
        )
    }
}

private val QUALITY_LABEL_REGEX = Regex("(\\d{2,4})p")

private fun parseQualityLabel(label: String?): Int? {
    if (label.isNullOrBlank()) return null
    return QUALITY_LABEL_REGEX.find(label)?.groupValues?.getOrNull(1)?.toIntOrNull()
}

/** The master playlist links the separate audio renditions. */
fun ManifestCandidate?.singlePlaybackUrl(): String? = this?.manifestUrl?.takeIf { it.isNotBlank() }

data class TrailerFormats(
    val client: String,
    val priority: Int,
    val progressive: List<TrailerTrack>,
    val adaptive: List<TrailerTrack>,
    val manifestUrl: String?,
)
