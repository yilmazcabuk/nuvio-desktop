@file:kotlinx.serialization.UseSerializers(com.nuvio.app.features.library.LibraryItemSerializer::class)

package com.nuvio.app.features.trakt

import co.touchlab.kermit.Logger
import com.nuvio.app.features.addons.RawHttpResponse
import com.nuvio.app.features.addons.httpRequestRaw
import com.nuvio.app.features.library.LibraryItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.getString
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private const val BASE_URL = "https://api.trakt.tv"
private const val MAX_VISIBLE_ERROR_MESSAGE_LENGTH = 240

typealias TraktLibraryUiState = TraktLibraryState

object TraktLibraryRepository {
    private val log = Logger.withTag("TraktLibrary")
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    internal val session = TraktLibrarySession(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        now = TraktPlatformClock::nowEpochMs,
        cache = SnapshotCache,
        isAuthenticated = { TraktAuthRepository.isAuthenticated.value },
        authorizedSource = { TraktAuthRepository.authorizedHeaders()?.let { Api(it) } },
        watchlistTitle = { getString(Res.string.trakt_watchlist) },
        loadError = ::traktLibraryLoadErrorMessage,
        warn = { message, error -> log.w(error) { message } },
    )

    val uiState: StateFlow<TraktLibraryUiState> = session.state
    fun ensureLoaded() = session.ensureLoaded()
    fun preloadListTabsAsync() = session.preloadListTabsAsync()
    fun onProfileChanged() = session.onProfileChanged()
    fun clearLocalState() = session.clearLocalState()
    fun currentListTabs() = session.currentListTabs().map { it.toStoredTab() }
    fun isInAnyList(itemId: String, itemType: String) = session.isInAnyList(itemId, itemType)
    suspend fun refreshNow() = session.refreshNow()
    suspend fun ensureFresh() = session.ensureFresh()
    suspend fun getMembershipSnapshot(item: LibraryItem) = TraktMembershipSnapshot(session.membership(item))
    suspend fun applyMembershipChanges(item: LibraryItem, changes: TraktMembershipChanges) =
        session.applyMembershipChanges(item, changes.desiredMembership)

    private object SnapshotCache : TraktLibraryCache {
        override fun load(): TraktLibraryState? {
            val payload = TraktLibraryStorage.loadPayload().orEmpty().trim()
            if (payload.isBlank()) return null
            val cached = runCatching {
                json.decodeFromString<StoredTraktLibraryPayload>(payload)
            }.onFailure {
                log.w { "Failed to parse cached Trakt library payload: ${it.message}" }
            }.getOrNull() ?: return null
            return buildTraktLibrary(
                listTabs = cached.listTabs.map { it.toLibraryList() },
                entriesByList = cached.entriesByList,
            )
        }

        override fun save(state: TraktLibraryState) {
            val payload = StoredTraktLibraryPayload(
                listTabs = state.listTabs.map { it.toStoredTab() },
                entriesByList = state.entriesByList,
            )
            TraktLibraryStorage.savePayload(json.encodeToString(payload))
        }

        override fun clear() = TraktLibraryStorage.savePayload("")
    }

    private class Api(private val headers: Map<String, String>) : TraktLibrarySource {
        override suspend fun personalLists(): List<TraktLibraryList> = fetchPersonalLists(headers)

        override suspend fun page(tab: TraktLibraryList?, movies: Boolean, number: Int): TraktLibraryPage {
            val path = when {
                tab != null -> "lists/${tab.pathId}/items/" + if (movies) "movie" else "show"
                movies -> "watchlist/movies/rank"
                else -> "watchlist/shows/rank"
            }
            val sort = tab?.let { buildSortQuery(it.sortBy, it.sortHow) }.orEmpty()
            val response = getJsonResponse(
                headers = headers,
                url = "$BASE_URL/users/me/$path?extended=full,images&page=$number&limit=$TRAKT_LIBRARY_PAGE_LIMIT$sort",
            )
            val items = json.decodeFromString<List<TraktListItemDto>>(response.body)
            return TraktLibraryPage(
                items = items.mapNotNull(::mapToLibraryItem),
                received = items.size,
                pageCount = response.headerInt("x-pagination-page-count"),
            )
        }

        override suspend fun change(item: LibraryItem, change: TraktLibraryChange) {
            val id = change.personalListId
            val path = if (id == null) "sync/watchlist" else "users/me/lists/$id/items"
            val suffix = if (change.add) "" else "/remove"
            val response = postJson(
                url = "$BASE_URL/$path$suffix",
                body = buildMutationBody(item),
                headers = headers,
            )
            if (change.add && !isSuccessfulAddResponse(response.body)) {
                val message = if (id == null) {
                    Res.string.trakt_error_add_watchlist_failed
                } else {
                    Res.string.trakt_error_add_list_failed
                }
                throw IllegalStateException(errorMessageForStatus(response.status, getString(message)))
            }
        }
    }

    private suspend fun traktLibraryLoadErrorMessage(error: Throwable): String {
        val fallback = getString(Res.string.trakt_library_load_failed)
        val detail = error.userVisibleMessage()
        return when {
            detail.isBlank() -> fallback
            detail.equals(fallback, ignoreCase = true) -> fallback
            else -> detail
        }
    }

    private fun Throwable.userVisibleMessage(): String {
        val raw = message?.trim()?.takeIf { it.isNotBlank() }
            ?: toString().trim()
        val firstLine = raw.lines().firstOrNull()?.trim().orEmpty()
        return if (firstLine.length <= MAX_VISIBLE_ERROR_MESSAGE_LENGTH) {
            firstLine
        } else {
            firstLine.take(MAX_VISIBLE_ERROR_MESSAGE_LENGTH).trimEnd() + "..."
        }
    }

    private suspend fun fetchPersonalLists(headers: Map<String, String>): List<TraktLibraryList> {
        val payload = getJson(headers = headers, url = "$BASE_URL/users/me/lists")
        val lists = json.decodeFromString<List<TraktListSummaryDto>>(payload)
        return lists
            .filter { it.type.equals("personal", ignoreCase = true) }
            .mapNotNull { list ->
                val traktId = list.ids?.trakt
                val listIdPath = traktId?.toString() ?: list.ids?.slug ?: return@mapNotNull null
                val fallbackTitle = traktId?.let { getString(Res.string.trakt_list_fallback_title, it) }
                    ?: "List $listIdPath"
                TraktLibraryList(
                    key = "$TRAKT_PERSONAL_LIST_PREFIX$listIdPath",
                    title = list.name?.ifBlank { null } ?: fallbackTitle,
                    isWatchlist = false,
                    traktListId = traktId,
                    slug = list.ids?.slug,
                    description = list.description,
                    privacy = TraktListPrivacy.fromApi(list.privacy).apiValue,
                    sortBy = list.sortBy,
                    sortHow = list.sortHow,
                )
            }
    }

    private suspend fun getJson(headers: Map<String, String>, url: String): String =
        getJsonResponse(headers, url).body

    private suspend fun getJsonResponse(
        headers: Map<String, String>,
        url: String,
    ): RawHttpResponse {
        val response = httpRequestRaw(
            method = "GET",
            url = url,
            headers = mapOf("Accept" to "application/json") + headers,
            body = "",
            followRedirects = true,
        )
        if (response.status !in 200..299) {
            throw IllegalStateException(errorMessageForStatus(response.status, getString(Res.string.trakt_error_request_failed)))
        }
        if (response.body.isBlank()) {
            throw IllegalStateException(getString(Res.string.trakt_error_empty_response))
        }
        return response
    }

    private suspend fun postJson(
        url: String,
        body: String,
        headers: Map<String, String>,
    ): RawHttpResponse {
        val response = httpRequestRaw(
            method = "POST",
            url = url,
            headers = mapOf(
                "Accept" to "application/json",
                "Content-Type" to "application/json",
            ) + headers,
            body = body,
            followRedirects = true,
        )
        if (response.status !in 200..299) {
            throw IllegalStateException(errorMessageForStatus(response.status, getString(Res.string.trakt_error_request_failed)))
        }
        return response
    }

    private fun RawHttpResponse.headerInt(name: String): Int? =
        headers.entries.firstOrNull { (key, _) -> key.equals(name, ignoreCase = true) }
            ?.value
            ?.substringBefore(',')
            ?.trim()
            ?.toIntOrNull()

    private fun buildSortQuery(sortBy: String?, sortHow: String?): String = buildString {
        sortBy?.takeIf { it.isNotBlank() }?.let { append("&sort_by=").append(it) }
        sortHow?.takeIf { it.isNotBlank() }?.let { append("&sort_how=").append(it) }
    }

    private suspend fun buildMutationBody(item: LibraryItem): String {
        val type = traktLibraryType(item.type)
        val ids = traktLibraryMutationIds(item)
        if (!ids.hasAnyId()) {
            throw IllegalStateException(getString(Res.string.trakt_error_missing_ids))
        }

        val request = if (type == "movie") {
            TraktListItemsMutationRequestDto(
                movies = listOf(
                    TraktListMovieRequestItemDto(
                        title = item.name,
                        year = traktLibraryYear(item.releaseInfo),
                        ids = TraktIdsDto(ids.trakt, ids.imdb, ids.tmdb),
                    ),
                ),
            )
        } else {
            TraktListItemsMutationRequestDto(
                shows = listOf(
                    TraktListShowRequestItemDto(
                        title = item.name,
                        year = traktLibraryYear(item.releaseInfo),
                        ids = TraktIdsDto(ids.trakt, ids.imdb, ids.tmdb),
                    ),
                ),
            )
        }
        return json.encodeToString(request)
    }

    private fun mapToLibraryItem(item: TraktListItemDto): LibraryItem? {
        val movie = item.movie
        val show = item.show
        val type = when (item.type?.lowercase()) {
            "movie" -> "movie"
            "show" -> "series"
            else -> return null
        }
        val media = when (type) {
            "movie" -> movie
            else -> show
        } ?: return null
        val ids = media.ids

        val id = traktLibraryItemId(ids?.toExternalIds(), item.id, type, media.title, media.year) ?: return null

        val poster = media.images.traktBestPosterUrl()
        val banner = media.images.traktBestBackdropUrl()
        val logo = media.images.traktBestLogoUrl()

        val savedAt = item.listedAt
            ?.takeIf { it.isNotBlank() }
            ?.let(TraktPlatformClock::parseIsoDateTimeToEpochMs)
            ?: TraktPlatformClock.nowEpochMs()

        return LibraryItem(
            id = id,
            type = type,
            name = media.title?.ifBlank { id } ?: id,
            poster = poster,
            banner = banner,
            logo = logo,
            description = media.overview,
            releaseInfo = media.year?.toString(),
            imdbRating = media.rating?.toString(),
            genres = media.genres.orEmpty(),
            traktRank = item.rank,
            imdbId = ids?.imdb?.takeIf { it.isNotBlank() },
            tmdbId = ids?.tmdb,
            traktId = ids?.trakt,
            savedAtEpochMs = savedAt,
        )
    }

    private fun isSuccessfulAddResponse(body: String): Boolean {
        if (body.isBlank()) return false
        val parsed = runCatching {
            json.decodeFromString<TraktListItemsMutationResponseDto>(body)
        }.getOrNull() ?: return false
        val added = parsed.added
        val existing = parsed.existing
        val addCount = (added?.movies ?: 0) + (added?.shows ?: 0) + (added?.seasons ?: 0) + (added?.episodes ?: 0)
        val existingCount = (existing?.movies ?: 0) + (existing?.shows ?: 0) + (existing?.seasons ?: 0) + (existing?.episodes ?: 0)
        return traktLibraryAddAccepted(addCount, existingCount)
    }

    private suspend fun errorMessageForStatus(status: Int, defaultMessage: String): String =
        when (status) {
            401, 403 -> getString(Res.string.trakt_error_authorization_expired)
            404 -> getString(Res.string.trakt_error_list_not_found)
            420 -> getString(Res.string.trakt_error_list_limit_reached)
            429 -> getString(Res.string.trakt_error_rate_limit_reached)
            else -> "$defaultMessage ($status)"
        }

    private fun TraktIdsDto.toExternalIds(): TraktExternalIds =
        TraktExternalIds(
            trakt = trakt,
            imdb = imdb,
            tmdb = tmdb,
        )
}

private fun TraktListTab.toLibraryList() = TraktLibraryList(
    key = key,
    title = title,
    isWatchlist = type == TraktListType.WATCHLIST,
    traktListId = traktListId,
    slug = slug,
    description = description,
    privacy = privacy?.apiValue,
    sortBy = sortBy,
    sortHow = sortHow,
)

private fun TraktLibraryList.toStoredTab() = TraktListTab(
    key = key,
    title = title,
    type = if (isWatchlist) TraktListType.WATCHLIST else TraktListType.PERSONAL,
    traktListId = traktListId,
    slug = slug,
    description = description,
    privacy = privacy?.let { TraktListPrivacy.fromApi(it) },
    sortBy = sortBy,
    sortHow = sortHow,
)

@Serializable
private data class StoredTraktLibraryPayload(
    val listTabs: List<TraktListTab> = emptyList(),
    val entriesByList: Map<String, List<LibraryItem>> = emptyMap(),
)

@Serializable
private data class TraktListSummaryDto(
    val name: String? = null,
    val description: String? = null,
    val privacy: String? = null,
    val type: String? = null,
    @SerialName("sort_by") val sortBy: String? = null,
    @SerialName("sort_how") val sortHow: String? = null,
    val ids: TraktListIdsDto? = null,
)

@Serializable
private data class TraktListIdsDto(
    val trakt: Long? = null,
    val slug: String? = null,
)

@Serializable
private data class TraktListItemDto(
    val rank: Int? = null,
    val id: Long? = null,
    @SerialName("listed_at") val listedAt: String? = null,
    val type: String? = null,
    val movie: TraktMediaDto? = null,
    val show: TraktMediaDto? = null,
)

@Serializable
private data class TraktMediaDto(
    val title: String? = null,
    val year: Int? = null,
    val ids: TraktIdsDto? = null,
    val overview: String? = null,
    val rating: Double? = null,
    val genres: List<String>? = null,
    val images: TraktImagesDto? = null,
)

@Serializable
private data class TraktIdsDto(
    val trakt: Int? = null,
    val imdb: String? = null,
    val tmdb: Int? = null,
)

@Serializable
private data class TraktListItemsMutationRequestDto(
    val movies: List<TraktListMovieRequestItemDto>? = null,
    val shows: List<TraktListShowRequestItemDto>? = null,
)

@Serializable
private data class TraktListItemsMutationResponseDto(
    val added: TraktListMutationCountDto? = null,
    val existing: TraktListMutationCountDto? = null,
    val deleted: TraktListMutationCountDto? = null,
)

@Serializable
private data class TraktListMutationCountDto(
    val movies: Int? = null,
    val shows: Int? = null,
    val seasons: Int? = null,
    val episodes: Int? = null,
)

@Serializable
private data class TraktListMovieRequestItemDto(
    val title: String? = null,
    val year: Int? = null,
    val ids: TraktIdsDto? = null,
)

@Serializable
private data class TraktListShowRequestItemDto(
    val title: String? = null,
    val year: Int? = null,
    val ids: TraktIdsDto? = null,
)
