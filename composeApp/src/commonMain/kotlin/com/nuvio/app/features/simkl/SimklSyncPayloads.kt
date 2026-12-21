package com.nuvio.app.features.simkl

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive

@Serializable
internal enum class StoredSimklMediaType(val apiValue: String) {
    @SerialName("shows") SHOWS("shows"),
    @SerialName("movies") MOVIES("movies"),
    @SerialName("anime") ANIME("anime"),
}

@Serializable
@SerialName("com.nuvio.app.features.simkl.SimklListStatus")
private enum class StoredListStatus {
    @SerialName("watching") WATCHING,
    @SerialName("plantowatch") PLAN_TO_WATCH,
    @SerialName("hold") ON_HOLD,
    @SerialName("completed") COMPLETED,
    @SerialName("dropped") DROPPED,
}

private object SimklListStatusSerializer : KSerializer<SimklListStatus> {
    private val wire = StoredListStatus.serializer()
    override val descriptor = wire.descriptor

    override fun serialize(encoder: Encoder, value: SimklListStatus) =
        wire.serialize(encoder, StoredListStatus.valueOf(value.name))

    override fun deserialize(decoder: Decoder): SimklListStatus =
        SimklListStatus.valueOf(wire.deserialize(decoder).name)
}

internal fun Map<String, JsonElement>.toDomainIds(): Map<String, SimklId> = mapValues { (_, value) ->
    val primitive = value.jsonPrimitive
    SimklId(primitive.content, primitive.isString)
}

private fun SimklId.toWire(): JsonElement =
    if (isText) JsonPrimitive(content) else Json.parseToJsonElement(content)

@Serializable
internal data class StoredSimklMedia(
    val title: String? = null,
    val poster: String? = null,
    val year: Int? = null,
    val runtime: Int? = null,
    val ids: Map<String, JsonElement> = emptyMap(),
)

internal fun StoredSimklMedia.toDomain() = SimklMedia(
    title = title,
    poster = poster,
    year = year,
    runtime = runtime,
    ids = ids.toDomainIds(),
)

internal fun SimklMedia.toWire() = StoredSimklMedia(
    title = title,
    poster = poster,
    year = year,
    runtime = runtime,
    ids = ids.mapValues { it.value.toWire() },
)

@Serializable
internal data class StoredSimklEpisodeMapping(
    val season: Int? = null,
    val episode: Int? = null,
)

internal fun StoredSimklEpisodeMapping.toDomain() = SimklEpisodeMapping(
    season = season,
    episode = episode,
)

internal fun SimklEpisodeMapping.toWire() = StoredSimklEpisodeMapping(
    season = season,
    episode = episode,
)

@Serializable
internal data class StoredSimklEpisodeIds(
    @SerialName("tvdb_id") val tvdbId: Long? = null,
)

internal fun StoredSimklEpisodeIds.toDomain() = SimklEpisodeIds(
    tvdbId = tvdbId,
)

internal fun SimklEpisodeIds.toWire() = StoredSimklEpisodeIds(
    tvdbId = tvdbId,
)

@Serializable
internal data class StoredSimklEpisode(
    val number: Int? = null,
    @SerialName("watched_at") val watchedAt: String? = null,
    val tvdb: StoredSimklEpisodeMapping? = null,
    val ids: StoredSimklEpisodeIds? = null,
)

internal fun StoredSimklEpisode.toDomain() = SimklEpisode(
    number = number,
    watchedAt = watchedAt,
    tvdb = tvdb?.toDomain(),
    ids = ids?.toDomain(),
)

internal fun SimklEpisode.toWire() = StoredSimklEpisode(
    number = number,
    watchedAt = watchedAt,
    tvdb = tvdb?.toWire(),
    ids = ids?.toWire(),
)

@Serializable
internal data class StoredSimklSeason(
    val number: Int? = null,
    val episodes: List<StoredSimklEpisode> = emptyList(),
)

internal fun StoredSimklSeason.toDomain() = SimklSeason(
    number = number,
    episodes = episodes.map { it.toDomain() },
)

internal fun SimklSeason.toWire() = StoredSimklSeason(
    number = number,
    episodes = episodes.map { it.toWire() },
)

@Serializable
internal data class StoredSimklLibraryEntry(
    val mediaType: StoredSimklMediaType = StoredSimklMediaType.SHOWS,
    val localPosterUrl: String? = null,
    @SerialName("added_to_watchlist_at") val addedToWatchlistAt: String? = null,
    @SerialName("last_watched_at") val lastWatchedAt: String? = null,
    @SerialName("user_rated_at") val userRatedAt: String? = null,
    @SerialName("user_rating") val userRating: Int? = null,
    @Serializable(with = SimklListStatusSerializer::class) val status: SimklListStatus? = null,
    @SerialName("last_watched") val lastWatched: String? = null,
    @SerialName("next_to_watch") val nextToWatch: String? = null,
    @SerialName("watched_episodes_count") val watchedEpisodesCount: Int = 0,
    @SerialName("total_episodes_count") val totalEpisodesCount: Int = 0,
    @SerialName("not_aired_episodes_count") val notAiredEpisodesCount: Int = 0,
    val show: StoredSimklMedia? = null,
    val movie: StoredSimklMedia? = null,
    @SerialName("anime_type") val animeType: String? = null,
    val seasons: List<StoredSimklSeason> = emptyList(),
)

internal fun StoredSimklLibraryEntry.toDomain() = SimklLibraryEntry(
    mediaType = SimklMediaType.valueOf(mediaType.name),
    localPosterUrl = localPosterUrl,
    addedToWatchlistAt = addedToWatchlistAt,
    lastWatchedAt = lastWatchedAt,
    userRatedAt = userRatedAt,
    userRating = userRating,
    status = status,
    lastWatched = lastWatched,
    nextToWatch = nextToWatch,
    watchedEpisodesCount = watchedEpisodesCount,
    totalEpisodesCount = totalEpisodesCount,
    notAiredEpisodesCount = notAiredEpisodesCount,
    show = show?.toDomain(),
    movie = movie?.toDomain(),
    animeType = animeType,
    seasons = seasons.map { it.toDomain() },
)

internal fun SimklLibraryEntry.toWire() = StoredSimklLibraryEntry(
    mediaType = StoredSimklMediaType.valueOf(mediaType.name),
    localPosterUrl = localPosterUrl,
    addedToWatchlistAt = addedToWatchlistAt,
    lastWatchedAt = lastWatchedAt,
    userRatedAt = userRatedAt,
    userRating = userRating,
    status = status,
    lastWatched = lastWatched,
    nextToWatch = nextToWatch,
    watchedEpisodesCount = watchedEpisodesCount,
    totalEpisodesCount = totalEpisodesCount,
    notAiredEpisodesCount = notAiredEpisodesCount,
    show = show?.toWire(),
    movie = movie?.toWire(),
    animeType = animeType,
    seasons = seasons.map { it.toWire() },
)

@Serializable
internal data class StoredSimklAllItemsResponse(
    val shows: List<StoredSimklLibraryEntry>? = null,
    val movies: List<StoredSimklLibraryEntry>? = null,
    val anime: List<StoredSimklLibraryEntry>? = null,
)

internal fun StoredSimklAllItemsResponse.toDomain() = SimklAllItemsResponse(
    shows = shows?.map { it.toDomain() },
    movies = movies?.map { it.toDomain() },
    anime = anime?.map { it.toDomain() },
)

internal fun SimklAllItemsResponse.toWire() = StoredSimklAllItemsResponse(
    shows = shows?.map { it.toWire() },
    movies = movies?.map { it.toWire() },
    anime = anime?.map { it.toWire() },
)

@Serializable
internal data class StoredSimklActivitySettings(
    val all: String? = null,
)

internal fun StoredSimklActivitySettings.toDomain() = SimklActivitySettings(
    all = all,
)

internal fun SimklActivitySettings.toWire() = StoredSimklActivitySettings(
    all = all,
)

@Serializable
internal data class StoredSimklActivityDomain(
    val all: String? = null,
    @SerialName("rated_at") val ratedAt: String? = null,
    val playback: String? = null,
    val plantowatch: String? = null,
    val watching: String? = null,
    val completed: String? = null,
    val hold: String? = null,
    val dropped: String? = null,
    @SerialName("removed_from_list") val removedFromList: String? = null,
)

internal fun StoredSimklActivityDomain.toDomain() = SimklActivityDomain(
    all = all,
    ratedAt = ratedAt,
    playback = playback,
    plantowatch = plantowatch,
    watching = watching,
    completed = completed,
    hold = hold,
    dropped = dropped,
    removedFromList = removedFromList,
)

internal fun SimklActivityDomain.toWire() = StoredSimklActivityDomain(
    all = all,
    ratedAt = ratedAt,
    playback = playback,
    plantowatch = plantowatch,
    watching = watching,
    completed = completed,
    hold = hold,
    dropped = dropped,
    removedFromList = removedFromList,
)

@Serializable
internal data class StoredSimklActivities(
    val all: String? = null,
    val settings: StoredSimklActivitySettings = StoredSimklActivitySettings(),
    @SerialName("tv_shows") val tvShows: StoredSimklActivityDomain = StoredSimklActivityDomain(),
    val movies: StoredSimklActivityDomain = StoredSimklActivityDomain(),
    val anime: StoredSimklActivityDomain = StoredSimklActivityDomain(),
)

internal fun StoredSimklActivities.toDomain() = SimklActivities(
    all = all,
    settings = settings.toDomain(),
    tvShows = tvShows.toDomain(),
    movies = movies.toDomain(),
    anime = anime.toDomain(),
)

internal fun SimklActivities.toWire() = StoredSimklActivities(
    all = all,
    settings = settings.toWire(),
    tvShows = tvShows.toWire(),
    movies = movies.toWire(),
    anime = anime.toWire(),
)

@Serializable
internal data class StoredSimklPlaybackEpisode(
    val season: Int? = null,
    val number: Int? = null,
    val title: String? = null,
    @SerialName("tvdb_season") val tvdbSeason: Int? = null,
    @SerialName("tvdb_number") val tvdbNumber: Int? = null,
)

internal fun StoredSimklPlaybackEpisode.toDomain() = SimklPlaybackEpisode(
    season = season,
    number = number,
    title = title,
    tvdbSeason = tvdbSeason,
    tvdbNumber = tvdbNumber,
)

internal fun SimklPlaybackEpisode.toWire() = StoredSimklPlaybackEpisode(
    season = season,
    number = number,
    title = title,
    tvdbSeason = tvdbSeason,
    tvdbNumber = tvdbNumber,
)

@Serializable
internal data class StoredSimklPlaybackSession(
    val id: Long? = null,
    val progress: Double = 0.0,
    @SerialName("paused_at") val pausedAt: String? = null,
    @SerialName("watched_at") val watchedAt: String? = null,
    val type: String? = null,
    val episode: StoredSimklPlaybackEpisode? = null,
    val show: StoredSimklMedia? = null,
    val anime: StoredSimklMedia? = null,
    val movie: StoredSimklMedia? = null,
)

internal fun StoredSimklPlaybackSession.toDomain() = SimklPlaybackSession(
    id = id,
    progress = progress,
    pausedAt = pausedAt,
    watchedAt = watchedAt,
    type = type,
    episode = episode?.toDomain(),
    show = show?.toDomain(),
    anime = anime?.toDomain(),
    movie = movie?.toDomain(),
)

internal fun SimklPlaybackSession.toWire() = StoredSimklPlaybackSession(
    id = id,
    progress = progress,
    pausedAt = pausedAt,
    watchedAt = watchedAt,
    type = type,
    episode = episode?.toWire(),
    show = show?.toWire(),
    anime = anime?.toWire(),
    movie = movie?.toWire(),
)

@Serializable
internal data class StoredSimklSyncSnapshot(
    val schemaVersion: Int = 1,
    val isInitialized: Boolean = false,
    val watermark: String? = null,
    val activities: StoredSimklActivities? = null,
    val entries: List<StoredSimklLibraryEntry> = emptyList(),
    val playback: List<StoredSimklPlaybackSession> = emptyList(),
    val lastSyncedAtEpochMs: Long? = null,
    val lastCheckedAtEpochMs: Long? = null,
)

internal fun StoredSimklSyncSnapshot.toDomain() = SimklSyncSnapshot(
    schemaVersion = schemaVersion,
    isInitialized = isInitialized,
    watermark = watermark,
    activities = activities?.toDomain(),
    entries = entries.map { it.toDomain() },
    playback = playback.map { it.toDomain() },
    lastSyncedAtEpochMs = lastSyncedAtEpochMs,
    lastCheckedAtEpochMs = lastCheckedAtEpochMs,
)

internal fun SimklSyncSnapshot.toWire() = StoredSimklSyncSnapshot(
    schemaVersion = schemaVersion,
    isInitialized = isInitialized,
    watermark = watermark,
    activities = activities?.toWire(),
    entries = entries.map { it.toWire() },
    playback = playback.map { it.toWire() },
    lastSyncedAtEpochMs = lastSyncedAtEpochMs,
    lastCheckedAtEpochMs = lastCheckedAtEpochMs,
)
