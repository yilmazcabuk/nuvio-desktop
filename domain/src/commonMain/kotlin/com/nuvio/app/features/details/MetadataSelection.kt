package com.nuvio.app.features.details

data class RelatedTitleOptions(
    val useTrakt: Boolean,
    val useSimkl: Boolean,
    val useTmdb: Boolean,
) {
    fun shouldEnrich(meta: MetaDetails): Boolean =
        useTrakt || !useTmdb || meta.moreLikeThisSource == null && meta.moreLikeThis.isNotEmpty()

    fun source(meta: MetaDetails, fallbackType: String): MoreLikeThisSource? {
        val supported = normalizeMoreLikeThisType(meta.type) != null || normalizeMoreLikeThisType(fallbackType) != null
        return when {
            supported && useSimkl -> MoreLikeThisSource.SIMKL
            supported && useTrakt -> MoreLikeThisSource.TRAKT
            useTmdb -> MoreLikeThisSource.TMDB
            else -> null
        }
    }
}

fun MetaDetails.embeddedStreams(videoId: String): List<com.nuvio.app.features.streams.StreamItem> {
    val videosWithStreams = videos.filter { it.streams.isNotEmpty() }
    if (videosWithStreams.isEmpty()) return emptyList()

    val directMatch = videosWithStreams.firstOrNull { it.id == videoId }
    if (directMatch != null) return directMatch.streams

    val parts = videoId.split(":")
    if (parts.size >= 3) {
        val season = parts[parts.size - 2].toIntOrNull()
        val episode = parts[parts.size - 1].toIntOrNull()
        if (season != null && episode != null) {
            val episodeMatch = videosWithStreams.firstOrNull { it.season == season && it.episode == episode }
            if (episodeMatch != null) return episodeMatch.streams
        }
    }

    val prefixMatch = videosWithStreams.firstOrNull { it.id.startsWith("$videoId:") }
    if (prefixMatch != null) return prefixMatch.streams

    if (videoId == id && videosWithStreams.size == 1) {
        return videosWithStreams.first().streams
    }

    if (videoId == id && videosWithStreams.isNotEmpty()) {
        return videosWithStreams.flatMap { it.streams }
    }

    return emptyList()
}
