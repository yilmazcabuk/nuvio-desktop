package com.nuvio.app.features.usenet

/** The content types the built-in Usenet search covers. */
val BUILT_IN_USENET_TYPES = setOf("movie", "series", "tv", "show")

/** Season and episode from an episode video id (tt123:1:2, tmdb:10:1:2); nulls when it has none. */
fun episodeNumbers(videoId: String): Pair<Int?, Int?> {
    val parts = videoId.split(':')
    if (parts.size < if (videoId.startsWith("tmdb:")) 4 else 3) return null to null
    return parts[parts.lastIndex - 1].toIntOrNull() to parts.last().toIntOrNull()
}

/**
 * Whether the built-in search can look up [videoId]: a movie, or an episode that names its season
 * and episode. A series id alone is not searched, so it must not count as playable.
 */
fun builtInUsenetCanSearch(type: String, videoId: String): Boolean {
    val kind = type.lowercase()
    if (kind !in BUILT_IN_USENET_TYPES) return false
    if (kind == "movie") return true
    val (season, episode) = episodeNumbers(videoId)
    return season != null && season >= 0 && episode != null && episode >= 1
}

/** The anime catalogs whose ids indexers do not know. */
val ANIME_ID_PREFIXES = setOf("kitsu", "mal", "anilist", "anidb")

/**
 * The absolute episode number of an anime catalog's episode id (kitsu:1:5 is episode 5); null for
 * any other id. These catalogs have no seasons: an episode id has exactly three parts.
 */
fun absoluteAnimeEpisodeNumber(videoId: String): Int? {
    val parts = videoId.trim().split(':')
    if (parts.size != 3 || parts[0].lowercase() !in ANIME_ID_PREFIXES) return null
    if (parts[1].isBlank() || parts[1].toLongOrNull() == null) return null
    return parts[2].toIntOrNull()
}

/** An anime catalog's episode or film as IMDb knows it; [season] and [episode] are null for a film. */
data class ImdbEquivalent(val imdbId: String, val season: Int?, val episode: Int?)

/**
 * The id of the meta that lists [videoId] when it is an anime catalog's id (kitsu:, mal:), which
 * indexers do not know: an episode's show (kitsu:1 for kitsu:1:5), or the film itself. Null for
 * any other id.
 */
fun animeMetaId(videoId: String, series: Boolean): String? {
    val id = videoId.trim()
    if (series) return id.takeIf { absoluteAnimeEpisodeNumber(it) != null }?.substringBeforeLast(':')
    val parts = id.split(':')
    return id.takeIf {
        parts.size == 2 && parts[0].lowercase() in ANIME_ID_PREFIXES && parts[1].toLongOrNull() != null
    }
}
