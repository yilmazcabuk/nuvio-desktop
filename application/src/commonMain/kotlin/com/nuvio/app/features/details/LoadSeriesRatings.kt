package com.nuvio.app.features.details

import com.nuvio.app.core.media.isEpisodicType

class LoadSeriesRatings(
    private val resolveTmdbId: suspend (id: String, type: String, fallbackImdbId: String?) -> String?,
    private val ratings: LoadEpisodeRatings,
) {
    suspend operator fun invoke(
        id: String,
        type: String,
        imdbId: String?,
        routeId: String,
        routeType: String,
        episodes: List<AddonEpisodeAirDate>,
    ): Map<Pair<Int, Int>, Double> {
        if (!type.isEpisodicType(includeAnime = false) ||
            episodes.none { it.season != null && it.episode != null }
        ) return emptyMap()

        val imdb = extractImdbId(id) ?: extractImdbId(routeId) ?: imdbId
        val tmdb = extractTmdbId(id)
            ?: extractTmdbId(routeId)
            ?: resolveTmdbId(id, type, imdbId)?.toIntOrNull()
            ?: resolveTmdbId(routeId, routeType, imdbId)?.toIntOrNull()
        if (imdb == null && tmdb == null) return emptyMap()

        return ratings(imdb, tmdb, episodes)
    }
}

private fun extractImdbId(value: String?): String? =
    value
        ?.trim()
        ?.split(':', '/', '?', '&')
        ?.firstOrNull { part -> part.startsWith("tt", ignoreCase = true) }
        ?.takeIf { it.length > 2 }

private fun extractTmdbId(value: String?): Int? {
    val trimmed = value?.trim().orEmpty()
    if (trimmed.isBlank()) return null
    return trimmed
        .takeIf { it.startsWith("tmdb:", ignoreCase = true) }
        ?.substringAfter(':')
        ?.substringBefore(':')
        ?.substringBefore('/')
        ?.toIntOrNull()
}
