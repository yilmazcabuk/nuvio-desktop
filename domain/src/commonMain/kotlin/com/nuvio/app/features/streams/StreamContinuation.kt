package com.nuvio.app.features.streams

class StreamContinuation(
    private val persistedBingeGroup: String?,
    persistedFilename: String?,
    private val persistedInfoHash: String?,
    season: Int?,
    episode: Int?,
) {
    val enabled: Boolean get() = persistedBingeGroup != null

    private val nextFilename = persistedFilename?.let { name ->
        val extracted = FilenameEpisodeMatcher.extractSeasonEpisode(name) ?: return@let name
        FilenameEpisodeMatcher.buildNextFilename(name, extracted.first, extracted.second, season, episode ?: 0) ?: name
    }

    fun <S : AutoPlayCandidate> match(
        allStreams: List<S>,
        filename: (S) -> String?,
        infoHash: (S) -> String?,
    ): S? {
        // Try binge group + filename first (most precise), then infoHash
        if (persistedBingeGroup != null) {
            if (nextFilename != null) {
                val bingeAndFilename = allStreams.firstOrNull { stream ->
                    stream.bingeGroup == persistedBingeGroup &&
                        FilenameEpisodeMatcher.matches(filename(stream), nextFilename)
                }
                if (bingeAndFilename != null) return bingeAndFilename
            }
            // InfoHash match (fallback when filename didn't match or was null)
            if (persistedInfoHash != null) {
                val bingeAndInfoHash = allStreams.firstOrNull { stream ->
                    stream.bingeGroup == persistedBingeGroup &&
                        infoHash(stream)?.equals(persistedInfoHash, ignoreCase = true) == true
                }
                if (bingeAndInfoHash != null) return bingeAndInfoHash
            }
        }

        return null
    }
}
