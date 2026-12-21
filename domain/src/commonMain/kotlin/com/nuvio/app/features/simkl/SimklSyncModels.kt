package com.nuvio.app.features.simkl

/** Identifier values may be numeric or textual. Preserve numeric spelling across cached snapshots. */
data class SimklId(val content: String, val isText: Boolean = true)

enum class SimklMediaType(val apiValue: String) {
    SHOWS("shows"),
    MOVIES("movies"),
    ANIME("anime"),
}

data class SimklMedia(
    val title: String? = null,
    val poster: String? = null,
    val year: Int? = null,
    val runtime: Int? = null,
    val ids: Map<String, SimklId> = emptyMap(),
)

data class SimklEpisodeMapping(
    val season: Int? = null,
    val episode: Int? = null,
)

data class SimklEpisodeIds(
    val tvdbId: Long? = null,
)

data class SimklEpisode(
    val number: Int? = null,
    val watchedAt: String? = null,
    val tvdb: SimklEpisodeMapping? = null,
    val ids: SimklEpisodeIds? = null,
)

data class SimklSeason(
    val number: Int? = null,
    val episodes: List<SimklEpisode> = emptyList(),
)

data class SimklLibraryEntry(
    val mediaType: SimklMediaType = SimklMediaType.SHOWS,
    val localPosterUrl: String? = null,
    val addedToWatchlistAt: String? = null,
    val lastWatchedAt: String? = null,
    val userRatedAt: String? = null,
    val userRating: Int? = null,
    val status: SimklListStatus? = null,
    val lastWatched: String? = null,
    val nextToWatch: String? = null,
    val watchedEpisodesCount: Int = 0,
    val totalEpisodesCount: Int = 0,
    val notAiredEpisodesCount: Int = 0,
    val show: SimklMedia? = null,
    val movie: SimklMedia? = null,
    val animeType: String? = null,
    val seasons: List<SimklSeason> = emptyList(),
) {
    val media: SimklMedia?
        get() = movie ?: show

    fun stableKey(): String? = media?.ids?.stableMediaId()?.let { id ->
        "${mediaType.apiValue}:$id"
    }

    /** True when this entry represents a movie — either a regular movie or an anime movie. */
    fun isMovieEntry(): Boolean =
        mediaType == SimklMediaType.MOVIES ||
            (mediaType == SimklMediaType.ANIME && animeType == "movie")
}

data class SimklAllItemsResponse(
    val shows: List<SimklLibraryEntry>? = null,
    val movies: List<SimklLibraryEntry>? = null,
    val anime: List<SimklLibraryEntry>? = null,
) {
    fun entriesFor(type: SimklMediaType): List<SimklLibraryEntry> = when (type) {
        SimklMediaType.SHOWS -> shows
        SimklMediaType.MOVIES -> movies
        SimklMediaType.ANIME -> anime
    }.orEmpty().map { entry -> entry.copy(mediaType = type) }

    fun presentTypes(): Set<SimklMediaType> = buildSet {
        if (shows != null) add(SimklMediaType.SHOWS)
        if (movies != null) add(SimklMediaType.MOVIES)
        if (anime != null) add(SimklMediaType.ANIME)
    }
}

data class SimklActivitySettings(
    val all: String? = null,
)

data class SimklActivityDomain(
    val all: String? = null,
    val ratedAt: String? = null,
    val playback: String? = null,
    val plantowatch: String? = null,
    val watching: String? = null,
    val completed: String? = null,
    val hold: String? = null,
    val dropped: String? = null,
    val removedFromList: String? = null,
)

data class SimklActivities(
    val all: String? = null,
    val settings: SimklActivitySettings = SimklActivitySettings(),
    val tvShows: SimklActivityDomain = SimklActivityDomain(),
    val movies: SimklActivityDomain = SimklActivityDomain(),
    val anime: SimklActivityDomain = SimklActivityDomain(),
) {
    fun domain(type: SimklMediaType): SimklActivityDomain = when (type) {
        SimklMediaType.SHOWS -> tvShows
        SimklMediaType.MOVIES -> movies
        SimklMediaType.ANIME -> anime
    }
}

data class SimklPlaybackEpisode(
    val season: Int? = null,
    val number: Int? = null,
    val title: String? = null,
    val tvdbSeason: Int? = null,
    val tvdbNumber: Int? = null,
)

data class SimklPlaybackSession(
    val id: Long? = null,
    val progress: Double = 0.0,
    val pausedAt: String? = null,
    val watchedAt: String? = null,
    val type: String? = null,
    val episode: SimklPlaybackEpisode? = null,
    val show: SimklMedia? = null,
    val anime: SimklMedia? = null,
    val movie: SimklMedia? = null,
) {
    val media: SimklMedia?
        get() = movie ?: anime ?: show

    val mediaType: SimklMediaType
        get() = when {
            movie != null -> SimklMediaType.MOVIES
            anime != null -> SimklMediaType.ANIME
            else -> SimklMediaType.SHOWS
        }
}

data class SimklSyncSnapshot(
    val schemaVersion: Int = 1,
    val isInitialized: Boolean = false,
    val watermark: String? = null,
    val activities: SimklActivities? = null,
    val entries: List<SimklLibraryEntry> = emptyList(),
    val playback: List<SimklPlaybackSession> = emptyList(),
    val lastSyncedAtEpochMs: Long? = null,
    val lastCheckedAtEpochMs: Long? = null,
)

fun Map<String, SimklId>.idValue(key: String): String? =
    get(key)?.content?.trim()?.takeIf(String::isNotBlank)

fun Map<String, SimklId>.simklIdValue(): String? =
    idValue("simkl") ?: idValue("simkl_id")

private fun Map<String, SimklId>.stableMediaId(): String? {
    simklIdValue()?.let { return "simkl:$it" }
    val keys = listOf("imdb", "tmdb", "tvdb", "mal", "anidb", "anilist", "kitsu")
    return keys.firstNotNullOfOrNull { key -> idValue(key)?.let { value -> "$key:$value" } }
}
