package com.nuvio.app.features.servers

import com.nuvio.app.core.sync.TransitionLock
import com.nuvio.app.features.details.MetaDetails
import com.nuvio.app.features.tracking.TrackingExternalIds
import com.nuvio.app.features.tracking.parseTrackingExternalIds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.Volatile

class MatchServerTitles(
    private val servers: ServerAccess,
    private val revision: () -> Int,
    private val cachedMeta: (String, String) -> MetaDetails?,
    private val fetchMeta: suspend (String, String) -> MetaDetails?,
    private val originalTitle: (Long, ServerMediaKind) -> String?,
    private val tmdbFromImdb: suspend (String, String) -> String?,
    private val imdbFromTmdb: suspend (Int, String) -> String?,
    private val scope: CoroutineScope,
    private val nowMs: () -> Long,
    private val lock: TransitionLock,
    private val info: (String) -> Unit,
    private val warn: (Throwable?, String) -> Unit,
) {
    private val indexes = mutableMapOf<String, IndexBuild>()
    private val convertedImdb = mutableMapOf<Long, String>()
    private val lookups = linkedMapOf<LookupKey, TitleLookup>()
    private val titleNames = linkedMapOf<String, TitleName>()

    fun request(type: String, videoId: String, season: Int?, episode: Int?): MatchRequest? {
        if (ServerItemRef.isServerId(videoId)) return null
        val kind = ServerMediaKind.fromContentType(type) ?: return null
        val parts = videoId.split(':')
        val parentSize = if (videoId.startsWith("tt")) 1 else 2
        val parentId = parts.take(parentSize).joinToString(":")
        val meta = cachedMeta(type, parentId)
        val metaImdb = meta?.imdbId?.takeIf { it.startsWith("tt") }
        val ids = parseTrackingExternalIds(parentId).mergeMissing(TrackingExternalIds(imdb = metaImdb))
        if (ids.catalogIds().isEmpty()) return null
        val nameKey = "${kind.contentType}:$parentId"
        val title = lock.locked {
            (meta?.titleName() ?: titleNames.remove(nameKey))?.also {
                titleNames.putBounded(nameKey, it, TITLE_NAME_CACHE_SIZE)
            }
        }
        val request = MatchRequest(kind, parentId, ids, name = title?.name, year = title?.year)
        if (kind == ServerMediaKind.MOVIE) return request
        val position = parts.drop(parentSize).map { it.toIntOrNull() }.takeIf { it.size == 2 }
        val requestedSeason = season ?: position?.get(0) ?: return null
        val requestedEpisode = episode ?: position?.get(1) ?: return null
        return request.copy(season = requestedSeason, episode = requestedEpisode)
    }

    fun supports(connection: ServerConnection, kind: ServerMediaKind): Boolean =
        connection.selectedLibraries(kind).isNotEmpty() &&
            servers.provider(connection)?.supports(ServerCapability.EXTERNAL_ID_LOOKUP) == true

    suspend fun match(connection: ServerConnection, request: MatchRequest, forceRefresh: Boolean): List<ServerItemRef> {
        val itemIds = titleItemIds(connection, request, forceRefresh)
        if (request.kind == ServerMediaKind.MOVIE) return itemIds.map { ServerItemRef(connection.id, it) }
        val season = request.season ?: return emptyList()
        val episode = request.episode ?: return emptyList()
        val catalogDate = cachedMeta(request.kind.contentType, request.parentId)
            ?.videos
            ?.firstOrNull { it.season == season && it.episode == episode }
            ?.released
        return itemIds.mapNotNull { seriesId ->
            val match = servers.call(connection.id) { provider, session ->
                provider.findEpisode(session, seriesId, season, episode)
            } ?: return@mapNotNull null
            match.takeIf { datesCompatible(catalogDate, it.premiereDate) }?.let { ServerItemRef(connection.id, it.itemId) }
        }
    }

    private suspend fun titleItemIds(connection: ServerConnection, request: MatchRequest, forceRefresh: Boolean): List<String> {
        val ids = withConvertedIds(request)
        val libraries = connection.selectedLibraries(request.kind)
        val original = ids.tmdb?.let { originalTitle(it, request.kind) }?.takeIf { it.isNotBlank() }
        val query = ServerTitleQuery(ids, request.name, request.year, original)
        lookupItemIds(connection, request.kind, query, libraries, forceRefresh)?.let { return it }
        if (request.name == null) {
            fetchTitleName(request)?.let { title ->
                val named = query.copy(name = title.name, year = title.year)
                lookupItemIds(connection, request.kind, named, libraries, forceRefresh)?.let { return it }
            }
        }
        return libraries.flatMap { index(connection, it, forceRefresh).lookup(ids) }.distinct()
    }

    private suspend fun lookupItemIds(
        connection: ServerConnection,
        kind: ServerMediaKind,
        query: ServerTitleQuery,
        libraries: List<ServerLibrary>,
        forceRefresh: Boolean,
    ): List<String>? {
        val key = LookupKey(connection.id, kind, query)
        val revision = revision()
        val now = nowMs()
        val lookup = lock.locked {
            lookups.remove(key)?.takeIf {
                !forceRefresh && !it.failed && it.revision == revision && now - it.startedAtMs < LOOKUP_TTL_MS
            }?.also { lookups[key] = it }
                ?: TitleLookup(revision, now).also { lookup ->
                    lookups.putBounded(key, lookup, LOOKUP_CACHE_SIZE)
                    scope.launch {
                        try {
                            lookup.result.complete(findTitle(connection, query, libraries))
                        } catch (error: Throwable) {
                            lookup.failed = true
                            lookup.result.completeExceptionally(error)
                            if (error is CancellationException) throw error
                        }
                    }
                }
        }
        var answered = false
        val itemIds = withTimeoutOrNull(LOOKUP_WAIT_MS) { lookup.result.await().also { answered = true } }
        if (!answered) throw ServerException(ServerFailure.INCOMPLETE)
        return itemIds
    }

    private suspend fun findTitle(
        connection: ServerConnection,
        query: ServerTitleQuery,
        libraries: List<ServerLibrary>,
    ): List<String>? = findServerTitles(libraries, query) { library ->
        servers.call(connection.id) { provider, session -> provider.lookupTitle(session, library, query) }
    }

    private suspend fun fetchTitleName(request: MatchRequest): TitleName? {
        val title = withTimeoutOrNull(META_WAIT_MS) {
            try {
                fetchMeta(request.kind.contentType, request.parentId)?.titleName()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                null
            }
        } ?: return null
        lock.locked { titleNames.putBounded("${request.kind.contentType}:${request.parentId}", title, TITLE_NAME_CACHE_SIZE) }
        return title
    }

    fun clear() {
        lock.locked {
            indexes.clear()
            lookups.clear()
            titleNames.clear()
            convertedImdb.clear()
        }
        scope.coroutineContext.cancelChildren()
    }

    private suspend fun index(connection: ServerConnection, library: ServerLibrary, forceRefresh: Boolean): LibraryIndex {
        val build = build(connection, library, forceRefresh)
        return withTimeoutOrNull(INDEX_WAIT_MS) { build.result.await() } ?: run {
            warn(null, "${connection.providerId} library ${library.name} was not indexed within ${INDEX_WAIT_MS}ms")
            throw ServerException(ServerFailure.INCOMPLETE)
        }
    }

    private fun build(connection: ServerConnection, library: ServerLibrary, forceRefresh: Boolean): IndexBuild {
        val key = "${connection.id}:${library.id}"
        val revision = revision()
        val now = nowMs()
        var cached = false
        val build = lock.locked {
            indexes[key]?.takeIf { existing ->
                !forceRefresh && !existing.failed && existing.revision == revision && now - existing.startedAtMs < INDEX_TTL_MS
            }?.also { cached = true } ?: IndexBuild(revision, now).also { indexes[key] = it }
        }
        if (cached) return build
        scope.launch {
            try {
                val entries = fetchEntries(connection, library)
                info("Indexed ${entries.size} items in ${connection.providerId} library ${library.name} in ${nowMs() - now}ms")
                build.result.complete(LibraryIndex(entries))
            } catch (error: Throwable) {
                build.failed = true
                build.result.completeExceptionally(error)
                if (error is CancellationException) throw error
                warn(error, "Indexing ${connection.providerId} library ${library.name} failed")
            }
        }
        return build
    }

    private suspend fun fetchEntries(connection: ServerConnection, library: ServerLibrary): List<ServerIndexEntry> =
        loadServerIndex { offset, limit ->
            servers.call(connection.id) { provider, session ->
                provider.externalIdIndex(session, library, offset, limit)
            }
        }

    private suspend fun withConvertedIds(request: MatchRequest): TrackingExternalIds {
        val ids = withConvertedImdb(request)
        if (ids.tmdb != null) return ids
        val imdb = ids.imdb ?: return ids
        val tmdb = withTimeoutOrNull(CONVERSION_TIMEOUT_MS) {
            runCatching { tmdbFromImdb(imdb, request.kind.contentType) }.getOrNull()
        }?.toLongOrNull() ?: return ids
        return ids.copy(tmdb = tmdb)
    }

    private suspend fun withConvertedImdb(request: MatchRequest): TrackingExternalIds {
        val ids = request.ids
        val tmdb = ids.tmdb
        if (ids.imdb != null || tmdb == null) return ids
        lock.locked { convertedImdb[tmdb] }?.let { return ids.copy(imdb = it) }
        val imdb = withTimeoutOrNull(CONVERSION_TIMEOUT_MS) {
            runCatching { imdbFromTmdb(tmdb.toInt(), request.kind.contentType) }.getOrNull()
        }?.takeIf { it.startsWith("tt") } ?: return ids
        lock.locked { convertedImdb[tmdb] = imdb }
        return ids.copy(imdb = imdb)
    }

    private class IndexBuild(val revision: Int, val startedAtMs: Long) {
        val result = CompletableDeferred<LibraryIndex>()
        @Volatile
        var failed = false
    }

    private data class TitleName(val name: String, val year: Int?)

    private fun MetaDetails.titleName(): TitleName? = name.takeIf { it.isNotBlank() }?.let {
        TitleName(it, releaseInfo?.let { release -> YEAR.find(release)?.value?.toIntOrNull() })
    }

    private data class LookupKey(val connectionId: String, val kind: ServerMediaKind, val query: ServerTitleQuery)

    private class TitleLookup(val revision: Int, val startedAtMs: Long) {
        val result = CompletableDeferred<List<String>?>()
        @Volatile
        var failed = false
    }

    private fun <K, V> MutableMap<K, V>.putBounded(key: K, value: V, limit: Int) {
        remove(key)
        put(key, value)
        if (size > limit) remove(keys.first())
    }

    companion object {
        private val YEAR = Regex("""\b\d{4}\b""")
        private const val INDEX_TTL_MS = 10 * 60_000L
        private const val INDEX_WAIT_MS = 12_000L
        private const val LOOKUP_TTL_MS = 10 * 60_000L
        private const val LOOKUP_WAIT_MS = 6_000L
        private const val LOOKUP_CACHE_SIZE = 300
        private const val META_WAIT_MS = 3_000L
        private const val TITLE_NAME_CACHE_SIZE = 200
        private const val CONVERSION_TIMEOUT_MS = 5_000L
    }
}
