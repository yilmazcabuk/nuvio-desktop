package com.nuvio.app.features.trailer

import kotlin.time.TimeSource

actual object TrailerPlaybackResolver {
    private val extractor by lazy { InAppYouTubeExtractor() }
    private val playback = ResolveTrailer(
        clock = TimeSource.Monotonic,
        extract = { extractor.extractPlaybackSource(it) },
        cacheHit = { TrailerExtractionPlatform.diagnostic("cache hit ageMs=$it") },
    )

    actual suspend fun resolveFromYouTubeUrl(youtubeUrl: String): TrailerPlaybackSource? =
        playback(youtubeUrl)

    actual suspend fun resolveSingleUrlFromYouTubeUrl(youtubeUrl: String): String? {
        if (youtubeUrl.isBlank()) return null
        return extractor.extractSingleUrl(youtubeUrl)
    }
}
