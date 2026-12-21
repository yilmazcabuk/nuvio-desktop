package com.nuvio.app.features.trakt

import co.touchlab.kermit.Logger
import com.nuvio.app.features.addons.RawHttpResponse
import com.nuvio.app.features.addons.httpGetTextWithHeaders
import com.nuvio.app.features.addons.httpRequestRaw
import com.nuvio.app.features.details.MetaDetailsRepository
import com.nuvio.app.features.tmdb.TmdbService
import com.nuvio.app.features.watchprogress.ContinueWatchingPreferencesRepository
import com.nuvio.app.features.watchprogress.WatchProgressEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.getString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

private const val BASE_URL = "https://api.trakt.tv"

typealias TraktProgressUiState = TraktProgressState

object TraktProgressRepository {
    private val log = Logger.withTag("TraktProgress")
    private val projection = TraktProgressProjection(
        now = TraktPlatformClock::nowEpochMs,
        parseDate = TraktPlatformClock::parseIsoDateTimeToEpochMs,
    )
    private val session = TraktProgressSession(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        now = TraktPlatformClock::nowEpochMs,
        projection = projection,
        authorizedSource = {
            TraktAuthRepository.authorizedHeaders()?.let { TraktProgressApi(it, projection) }
        },
        isAuthenticated = { TraktAuthRepository.isAuthenticated.value },
        progressEnabled = {
            TraktAuthRepository.ensureLoaded()
            TraktSettingsRepository.ensureLoaded()
            shouldUseTraktProgress(
                isAuthenticated = TraktAuthRepository.isAuthenticated.value,
                source = TraktSettingsRepository.uiState.value.watchProgressSource,
            )
        },
        historyDays = { TraktSettingsRepository.uiState.value.continueWatchingDaysCap },
        useFurthest = {
            ContinueWatchingPreferencesRepository.ensureLoaded()
            ContinueWatchingPreferencesRepository.uiState.value.upNextFromFurthestEpisode
        },
        tmdbToImdb = { id, type -> TmdbService.tmdbToImdb(tmdbId = id, mediaType = type) },
        fetchMeta = { type, id -> MetaDetailsRepository.fetch(type = type, id = id) },
        resolveEpisode = { id, season, episode, title ->
            TraktEpisodeMappingService.resolveAddonEpisodeMapping(
                contentId = id,
                contentType = "series",
                season = season,
                episode = episode,
                episodeTitle = title,
            )
        },
        loadError = { getString(Res.string.trakt_progress_load_failed) },
        warn = { message -> log.w { message } },
    )

    val uiState: StateFlow<TraktProgressUiState> = session.state

    fun getShowIdSiblings() = session.getShowIdSiblings()
    fun ensureLoaded() = session.ensureLoaded()
    fun isShowHiddenFromProgress(contentId: String) = session.isShowHiddenFromProgress(contentId)
    fun onProfileChanged() = session.onProfileChanged()
    fun clearLocalState() = session.clearLocalState()
    fun refreshAsync() = session.refreshAsync()
    suspend fun refreshNow() = session.refreshNow()
    suspend fun invalidateAndRefresh() = session.invalidateAndRefresh()
    suspend fun refreshEpisodeProgress(contentId: String, forceRefresh: Boolean = false) =
        withContext(Dispatchers.Default) { session.refreshEpisodeProgress(contentId, forceRefresh) }

    fun applyOptimisticProgress(entry: WatchProgressEntry) = session.applyOptimisticProgress(entry)
    fun applyOptimisticRemoval(videoId: String) = session.applyOptimisticRemoval(videoId)
    fun applyOptimisticRemoval(contentId: String, seasonNumber: Int? = null, episodeNumber: Int? = null) =
        session.applyOptimisticRemoval(contentId, seasonNumber, episodeNumber)

    suspend fun removeProgress(contentId: String, seasonNumber: Int? = null, episodeNumber: Int? = null) =
        session.removeProgress(contentId, seasonNumber, episodeNumber)
}

private class TraktProgressApi(
    private val headers: Map<String, String>,
    private val projection: TraktProgressProjection,
) : TraktProgressSource {
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun activity(): TraktActivity {
        val payload = httpGetTextWithHeaders(url = "$BASE_URL/sync/last_activities", headers = headers)
        val response = json.decodeFromString<TraktLastActivitiesResponse>(payload)
        return TraktActivity(
            response.movies?.pausedAt,
            response.movies?.watchedAt,
            response.episodes?.pausedAt,
            response.episodes?.watchedAt,
        )
    }

    override suspend fun playback(episodes: Boolean): List<TraktPlayback> {
        val type = if (episodes) "episodes" else "movies"
        val payload = httpGetTextWithHeaders(url = "$BASE_URL/sync/playback/$type", headers = headers)
        return json.decodeFromString<List<TraktPlaybackItem>>(payload).map { item ->
            TraktPlayback(
                id = item.id,
                progress = item.progress,
                pausedAt = item.pausedAt,
                movie = if (episodes) null else item.movie?.toProgressMedia(),
                show = if (episodes) item.show?.toProgressMedia() else null,
                episode = item.episode?.toProgressEpisode(),
            )
        }
    }

    override suspend fun deletePlayback(id: Long) {
        httpRequestRaw(method = "DELETE", url = "$BASE_URL/sync/playback/$id", headers = headers, body = "")
    }

    override suspend fun hiddenShows(): List<TraktIdentifierSet>? {
        val items = readAllTraktPages(
            pageLimit = 1000,
            fetchPage = { page, limit ->
                httpGetTextWithHeaders(
                    url = "$BASE_URL/users/hidden/dropped?type=show&page=$page&limit=$limit",
                    headers = headers,
                )
            },
            decodePage = { payload -> json.decodeFromString<List<TraktHiddenItem>>(payload) },
        ) ?: return null

        return items.mapNotNull { it.show?.ids }
    }

    override suspend fun watchedShows(): List<TraktWatchedShow> =
        TraktWatchedShowSnapshotRepository.get(headers).map { item ->
            TraktWatchedShow(
                show = item.show?.let { TraktProgressMedia(it.ids?.toExternalIds(), it.title) },
                lastWatchedAt = item.lastWatchedAt,
                seasons = item.seasons.orEmpty().map { season ->
                    TraktWatchedSeason(
                        number = season.number,
                        episodes = season.episodes.orEmpty().map { episode ->
                            TraktWatchedEpisode(episode.number, episode.plays, episode.lastWatchedAt)
                        },
                    )
                },
            )
        }

    override suspend fun episodeHistory(maxPages: Int, cutoffMs: Long?): List<WatchProgressEntry>? {
        return collectRecentTraktEpisodeHistory(
            maxPages = maxPages,
            cutoffMs = cutoffMs,
            fetchPage = { page ->
                val url = buildString {
                    append("$BASE_URL/sync/history/episodes?page=$page&limit=$HISTORY_PAGE_LIMIT")
                    cutoffMs?.let { append("&start_at=").append(epochMsToTraktIso(it)) }
                }
                httpRequestRaw(
                    method = "GET",
                    url = url,
                    headers = headers,
                    body = "",
                )
            },
            decodePage = { body -> json.decodeFromString<List<TraktHistoryEpisodeItem>>(body) },
            mapItem = { item, fallbackIndex ->
                projection.mapHistoryEpisode(
                    item.show?.toProgressMedia(),
                    item.episode?.toProgressEpisode(),
                    item.watchedAt,
                    fallbackIndex,
                )
            },
        )
    }

    override suspend fun movieHistory(cutoffMs: Long?): List<WatchProgressEntry> {
        val url = buildString {
            append("$BASE_URL/sync/history/movies?limit=$HISTORY_PAGE_LIMIT")
            cutoffMs?.let { append("&start_at=").append(epochMsToTraktIso(it)) }
        }
        val payload = httpGetTextWithHeaders(url = url, headers = headers)
        return json.decodeFromString<List<TraktHistoryMovieItem>>(payload)
            .mapIndexedNotNull { index, item ->
                projection.mapHistoryMovie(item.movie?.toProgressMedia(), item.watchedAt, index)
            }
    }

    override suspend fun watchedSeasons(pathId: String): List<TraktWatchedSeason>? {
        val response = httpRequestRaw(
            method = "GET",
            url = "$BASE_URL/shows/$pathId/progress/watched?hidden=false&specials=false&count_specials=false",
            headers = headers,
            body = "",
        )
        if (response.status !in 200..299) return null

        val progress = runCatching {
            json.decodeFromString<TraktShowProgressResponse>(response.body)
        }.getOrNull() ?: return null

        return progress.seasons.orEmpty().map { season ->
            TraktWatchedSeason(
                number = season.number,
                episodes = season.episodes.orEmpty().map { episode ->
                    TraktWatchedEpisode(episode.number, if (episode.completed == true) 1 else 0, episode.lastWatchedAt)
                },
            )
        }
    }

    override suspend fun searchShow(tmdbId: Int): TraktIdentifierSet? {
        val response = httpRequestRaw(
            method = "GET",
            url = "$BASE_URL/search/tmdb/$tmdbId?type=show",
            headers = headers,
            body = "",
        )
        if (response.status !in 200..299) return null
        return json.decodeFromString<List<TraktSearchResult>>(response.body).firstOrNull()?.show?.ids
    }
}

private fun TraktMedia.toProgressMedia() = TraktProgressMedia(ids, title)

private fun TraktEpisode.toProgressEpisode() =
    TraktProgressEpisode(season, number, title, ids?.trakt?.let { "trakt:$it" })

internal suspend fun <T> collectRecentTraktEpisodeHistory(
    maxPages: Int,
    cutoffMs: Long?,
    fetchPage: suspend (page: Int) -> RawHttpResponse,
    decodePage: (String) -> List<T>,
    mapItem: (item: T, fallbackIndex: Int) -> WatchProgressEntry?,
): List<WatchProgressEntry>? {
    return readTraktEpisodeHistory(
        maxPages = maxPages,
        cutoffMs = cutoffMs,
        fetchPage = { page ->
            val response = fetchPage(page)
            if (response.status !in 200..299) null else runCatching {
                TraktHistoryPage(decodePage(response.body), response.headerInt("x-pagination-page-count"))
            }.getOrNull()
        },
        mapItem = mapItem,
        timestamp = WatchProgressEntry::lastUpdatedEpochMs,
        showId = WatchProgressEntry::parentMetaId,
    )
}

private fun RawHttpResponse.headerInt(name: String): Int? =
    headers[name.lowercase()]
        ?.substringBefore(',')
        ?.trim()
        ?.toIntOrNull()

@Serializable
private data class TraktPlaybackItem(
    @SerialName("id") val id: Long? = null,
    @SerialName("progress") val progress: Float? = null,
    @SerialName("paused_at") val pausedAt: String? = null,
    @SerialName("movie") val movie: TraktMedia? = null,
    @SerialName("show") val show: TraktMedia? = null,
    @SerialName("episode") val episode: TraktEpisode? = null,
)

@Serializable
private data class TraktLastActivitiesResponse(
    @SerialName("all") val all: String? = null,
    @SerialName("movies") val movies: TraktLastActivitiesMedia? = null,
    @SerialName("episodes") val episodes: TraktLastActivitiesMedia? = null,
)

@Serializable
private data class TraktLastActivitiesMedia(
    @SerialName("watched_at") val watchedAt: String? = null,
    @SerialName("paused_at") val pausedAt: String? = null,
)

@Serializable
private data class TraktHistoryEpisodeItem(
    @SerialName("watched_at") val watchedAt: String? = null,
    @SerialName("show") val show: TraktMedia? = null,
    @SerialName("episode") val episode: TraktEpisode? = null,
)

@Serializable
private data class TraktHistoryMovieItem(
    @SerialName("watched_at") val watchedAt: String? = null,
    @SerialName("movie") val movie: TraktMedia? = null,
)

@Serializable
private data class TraktMedia(
    @SerialName("title") val title: String? = null,
    @SerialName("ids") val ids: TraktExternalIds? = null,
)

@Serializable
private data class TraktEpisode(
    @SerialName("title") val title: String? = null,
    @SerialName("season") val season: Int? = null,
    @SerialName("number") val number: Int? = null,
    @SerialName("ids") val ids: TraktExternalIds? = null,
)

@Serializable
private data class TraktShowProgressResponse(
    @SerialName("aired") val aired: Int? = null,
    @SerialName("completed") val completed: Int? = null,
    @SerialName("seasons") val seasons: List<TraktShowProgressSeason>? = null,
)

@Serializable
private data class TraktShowProgressSeason(
    @SerialName("number") val number: Int? = null,
    @SerialName("episodes") val episodes: List<TraktShowProgressEpisode>? = null,
)

@Serializable
private data class TraktShowProgressEpisode(
    @SerialName("number") val number: Int? = null,
    @SerialName("completed") val completed: Boolean? = null,
    @SerialName("last_watched_at") val lastWatchedAt: String? = null,
)

@Serializable
private data class TraktSearchResult(
    @SerialName("type") val type: String? = null,
    @SerialName("score") val score: Float? = null,
    @SerialName("show") val show: TraktMedia? = null,
    @SerialName("movie") val movie: TraktMedia? = null,
)

@Serializable
private data class TraktHiddenItem(
    @SerialName("hidden_at") val hiddenAt: String? = null,
    @SerialName("type") val type: String? = null,
    @SerialName("show") val show: TraktMedia? = null,
    @SerialName("movie") val movie: TraktMedia? = null,
)
