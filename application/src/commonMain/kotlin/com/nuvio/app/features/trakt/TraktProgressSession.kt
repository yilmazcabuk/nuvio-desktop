package com.nuvio.app.features.trakt

import com.nuvio.app.features.details.MetaDetails
import com.nuvio.app.features.watchprogress.WatchProgressEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

private const val HISTORY_MAX_PAGES = 5
private const val HISTORY_MAX_PAGES_ALL = 20
private const val METADATA_FETCH_TIMEOUT_MS = 3_500L
private const val METADATA_FETCH_CONCURRENCY = 5
private const val METADATA_HYDRATION_LIMIT = 110
private const val REFRESH_BASE_INTERVAL_MS = 60L * 1000L
private const val EPISODE_PROGRESS_CACHE_TTL_MS = 30L * 60L * 1000L
private const val EPISODE_PROGRESS_FETCH_THROTTLE_MS = 60L * 1000L

data class TraktActivity(
    val moviePause: String?,
    val movieWatch: String?,
    val episodePause: String?,
    val episodeWatch: String?,
)

/** A remote session bound to one profile for the duration of a refresh. */
interface TraktProgressSource {
    suspend fun activity(): TraktActivity
    suspend fun playback(episodes: Boolean): List<TraktPlayback>
    suspend fun deletePlayback(id: Long)
    suspend fun hiddenShows(): List<TraktIdentifierSet>?
    suspend fun watchedShows(): List<TraktWatchedShow>
    suspend fun episodeHistory(maxPages: Int, cutoffMs: Long?): List<WatchProgressEntry>?
    suspend fun movieHistory(cutoffMs: Long?): List<WatchProgressEntry>
    suspend fun watchedSeasons(pathId: String): List<TraktWatchedSeason>?
    suspend fun searchShow(tmdbId: Int): TraktIdentifierSet?
}

data class TraktProgressState(
    val entries: List<WatchProgressEntry> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val hasLoadedRemoteProgress: Boolean = false,
)

private data class TraktMetadataHydrationResult(
    val entries: List<WatchProgressEntry>,
    val meta: MetaDetails?,
)

class TraktProgressSession(
    private val scope: CoroutineScope,
    private val now: () -> Long,
    private val projection: TraktProgressProjection,
    private val authorizedSource: suspend () -> TraktProgressSource?,
    private val isAuthenticated: () -> Boolean,
    private val progressEnabled: suspend () -> Boolean,
    private val historyDays: () -> Int,
    private val useFurthest: suspend () -> Boolean,
    private val tmdbToImdb: suspend (Int, String) -> String?,
    private val fetchMeta: suspend (String, String) -> MetaDetails?,
    private val resolveEpisode: suspend (String, Int, Int, String?) -> EpisodeMappingEntry?,
    private val loadError: suspend () -> String,
    private val warn: (String) -> Unit,
) {
    private val _state = MutableStateFlow(TraktProgressState())
    val state: StateFlow<TraktProgressState> = _state.asStateFlow()

    private val hiddenProgressShowIds = MutableStateFlow<Set<String>>(emptySet())
    private val optimistic = TraktPendingProgress(now)

    private var hasLoaded = false
    private var refreshRequestId: Long = 0L
    private val refreshJobMutex = Mutex()
    private var inFlightRefresh: Deferred<Unit>? = null
    private var metadataHydrationJob: Job? = null
    private var remoteEntriesSnapshot: List<WatchProgressEntry> = emptyList()
    private var refreshIntervalMs = REFRESH_BASE_INTERVAL_MS
    private var lastKnownMoviesWatchedAt: String? = null
    private var lastKnownEpisodeActivityFingerprint: String? = null
    private var lastKnownActivityFingerprint: String? = null
    private val episodeProgressMutex = Mutex()
    private val episodeProgressFetchedAtMsByContentId = mutableMapOf<String, Long>()
    private val episodeProgressLastAttemptAtMsByContentId = mutableMapOf<String, Long>()
    private val inFlightEpisodeProgressContentIds = mutableSetOf<String>()
    private var showIndex = TraktShowIndex()

    fun getShowIdSiblings(): Map<String, Set<String>> = showIndex.siblings

    init {
        scope.launch {
            while (true) {
                delay(refreshIntervalMs)
                if (!progressEnabled()) {
                    resetRefreshInterval()
                    continue
                }

                runCatching {
                    refreshIfActivityChanged()
                }.onFailure { error ->
                    if (error is CancellationException) throw error
                    warn("Periodic Trakt activity refresh failed: ${error.message}")
                }
                resetRefreshInterval()
            }
        }
    }

    fun ensureLoaded() {
        if (hasLoaded) return
        hasLoaded = true
    }

    fun isShowHiddenFromProgress(contentId: String): Boolean =
        showIndex.isHidden(contentId, hiddenProgressShowIds.value)

    fun onProfileChanged() {
        invalidateInFlightRefreshes()
        hasLoaded = false
        remoteEntriesSnapshot = emptyList()
        optimistic.clear()
        hiddenProgressShowIds.value = emptySet()
        resetActivitySnapshot()
        resetShowProgressCaches()
        _state.value = TraktProgressState()
        ensureLoaded()
    }

    fun clearLocalState() {
        invalidateInFlightRefreshes()
        hasLoaded = false
        remoteEntriesSnapshot = emptyList()
        optimistic.clear()
        hiddenProgressShowIds.value = emptySet()
        resetActivitySnapshot()
        resetShowProgressCaches()
        _state.value = TraktProgressState()
    }

    fun refreshAsync() {
        scope.launch {
            refreshNow()
        }
    }

    suspend fun refreshNow() {
        ensureLoaded()
        val refresh = refreshJobMutex.withLock {
            inFlightRefresh?.takeIf { it.isActive } ?: scope.async {
                refreshNowInternal()
            }.also { inFlightRefresh = it }
        }

        try {
            refresh.await()
        } finally {
            refreshJobMutex.withLock {
                if (inFlightRefresh == refresh && refresh.isCompleted) {
                    inFlightRefresh = null
                }
            }
        }
    }

    suspend fun invalidateAndRefresh() {
        ensureLoaded()
        invalidateInFlightRefreshes()
        resetActivitySnapshot()
        episodeProgressMutex.withLock {
            episodeProgressFetchedAtMsByContentId.clear()
            episodeProgressLastAttemptAtMsByContentId.clear()
            inFlightEpisodeProgressContentIds.clear()
        }
        refreshNow()
    }

    suspend fun refreshEpisodeProgress(
        contentId: String,
        forceRefresh: Boolean = false,
    ) {
        ensureLoaded()
        val normalizedContentId = contentId.trim()
        if (normalizedContentId.isBlank()) return
        val source = authorizedSource() ?: return
        val cacheKey = canonicalTraktLookupKey(normalizedContentId)
        val requestId = refreshRequestId
        val startedAt = now()

        episodeProgressMutex.withLock {
            val lastFetchedAt = episodeProgressFetchedAtMsByContentId[cacheKey] ?: 0L
            val isFresh = lastFetchedAt > 0L && startedAt - lastFetchedAt <= EPISODE_PROGRESS_CACHE_TTL_MS
            if (!forceRefresh && isFresh) return

            val lastAttemptAt = episodeProgressLastAttemptAtMsByContentId[cacheKey] ?: 0L
            if (!forceRefresh && startedAt - lastAttemptAt < EPISODE_PROGRESS_FETCH_THROTTLE_MS) return

            if (!inFlightEpisodeProgressContentIds.add(cacheKey)) return
            episodeProgressLastAttemptAtMsByContentId[cacheKey] = startedAt
        }

        try {
            val entries = fetchEpisodeProgressEntries(source = source, contentId = normalizedContentId)
            if (!isLatestRefreshRequest(requestId)) return
            remoteEntriesSnapshot = mergeNewestByVideoId(remoteEntriesSnapshot + entries)
            optimistic.reconcile(remoteEntriesSnapshot)
            publishProgressState(entries = remoteEntriesSnapshot)
            episodeProgressMutex.withLock {
                episodeProgressFetchedAtMsByContentId[cacheKey] = now()
            }
            if (entries.isNotEmpty()) {
                launchHydration(requestId = refreshRequestId, entries = _state.value.entries)
            }
        } finally {
            episodeProgressMutex.withLock {
                inFlightEpisodeProgressContentIds.remove(cacheKey)
            }
        }
    }

    private suspend fun refreshIfActivityChanged() {
        val source = authorizedSource() ?: return
        if (hasActivityChanged(source) || !_state.value.hasLoadedRemoteProgress) {
            refreshNow()
        }
    }

    private suspend fun hasActivityChanged(source: TraktProgressSource): Boolean {
        val activities = runCatching { source.activity() }
            .onFailure { error -> if (error is CancellationException) throw error }
            .getOrNull() ?: return !_state.value.hasLoadedRemoteProgress

        val moviesWatchedAt = activities.movieWatch
        if (moviesWatchedAt != lastKnownMoviesWatchedAt) {
            lastKnownMoviesWatchedAt = moviesWatchedAt
        }

        val episodeFingerprint = listOfNotNull(
            activities.episodePause,
            activities.episodeWatch,
        ).joinToString("|")
        if (episodeFingerprint != lastKnownEpisodeActivityFingerprint) {
            lastKnownEpisodeActivityFingerprint = episodeFingerprint
            episodeProgressMutex.withLock {
                episodeProgressFetchedAtMsByContentId.clear()
            }
        }

        val fingerprint = listOfNotNull(
            activities.moviePause,
            activities.movieWatch,
            activities.episodePause,
            activities.episodeWatch,
        ).joinToString("|")
        val changed = fingerprint != lastKnownActivityFingerprint
        lastKnownActivityFingerprint = fingerprint
        return changed
    }

    private fun resetRefreshInterval() {
        refreshIntervalMs = REFRESH_BASE_INTERVAL_MS
    }

    private fun resetActivitySnapshot() {
        lastKnownMoviesWatchedAt = null
        lastKnownEpisodeActivityFingerprint = null
        lastKnownActivityFingerprint = null
        refreshIntervalMs = REFRESH_BASE_INTERVAL_MS
    }

    private fun resetShowProgressCaches() {
        showIndex = TraktShowIndex()
        episodeProgressFetchedAtMsByContentId.clear()
        episodeProgressLastAttemptAtMsByContentId.clear()
        inFlightEpisodeProgressContentIds.clear()
    }

    private suspend fun refreshNowInternal() {
        ensureLoaded()
        val requestId = nextRefreshRequestId()
        val source = authorizedSource()
        if (!isLatestRefreshRequest(requestId)) return
        if (source == null) {
            remoteEntriesSnapshot = emptyList()
            optimistic.clear()
            _state.value = TraktProgressState()
            return
        }

        publishProgressState(isLoading = true, errorMessage = null)

        val playbackEntries = runCatching {
            fetchPlaybackEntries(source)
        }.onFailure { error ->
            if (error is CancellationException) throw error
            warn("Failed to refresh Trakt progress: ${error.message}")
        }.getOrNull()

        if (playbackEntries == null) {
            if (!isLatestRefreshRequest(requestId)) return
            // The activity fingerprint already counts this change, so without clearing it the next
            // poll would see nothing new and the last snapshot would stay until the next activity.
            lastKnownActivityFingerprint = null
            _state.value = _state.value.copy(
                isLoading = false,
                errorMessage = loadError(),
            )
            return
        }
        if (!isLatestRefreshRequest(requestId)) return

        // Merge new playback entries into the existing state rather than replacing it wholesale.
        // This prevents the CW list from briefly losing "next up" seeds (like One Piece) for the
        // ~2.8s gap between fetchPlaybackEntries completing and the full sync finishing.
        val existingEntries = remoteEntriesSnapshot
        remoteEntriesSnapshot = if (existingEntries.isEmpty()) {
            playbackEntries
        } else {
            mergeNewestByVideoId(existingEntries + playbackEntries)
        }
        publishProgressState(
            entries = remoteEntriesSnapshot,
            isLoading = true,
            errorMessage = null,
            hasLoadedRemoteProgress = false,
        )

        val completedEntries = runCatching {
            coroutineScope {
                val history = async { fetchHistoryEntries(source) }
                val watchedShowSeeds = async { fetchWatchedShowSeedEntries(source, requestId) }
                val hiddenShows = async { fetchHiddenShowIds(source) }

                val list = history.await() + watchedShowSeeds.await()
                val hidden = hiddenShows.await()
                if (hidden != null && isLatestRefreshRequest(requestId)) hiddenProgressShowIds.value = hidden
                list
            }
        }.onFailure { error ->
            if (error is CancellationException) throw error
            warn("Failed to fetch Trakt history snapshot: ${error.message}")
        }.getOrNull()

        if (completedEntries == null) {
            if (!isLatestRefreshRequest(requestId)) return
            publishProgressState(
                isLoading = false,
                errorMessage = null,
                hasLoadedRemoteProgress = false,
            )
            return
        }

        if (!isLatestRefreshRequest(requestId)) return

        remoteEntriesSnapshot = mergeNewestByVideoId(playbackEntries + completedEntries)
        optimistic.reconcile(remoteEntriesSnapshot)

        publishProgressState(
            entries = remoteEntriesSnapshot,
            isLoading = false,
            errorMessage = null,
            hasLoadedRemoteProgress = true,
        )

        val visibleEntries = _state.value.entries
        if (visibleEntries.isNotEmpty()) {
            launchHydration(requestId = requestId, entries = visibleEntries)
        }
    }

    private fun launchHydration(
        requestId: Long,
        entries: List<WatchProgressEntry>,
    ) {
        metadataHydrationJob?.cancel()
        metadataHydrationJob = scope.launch {
            runCatching {
                hydrateEntriesFromAddonMeta(
                    requestId = requestId,
                    entries = entries,
                )
            }.onFailure { error ->
                if (error is CancellationException) throw error
                warn("Failed to hydrate Trakt metadata: ${error.message}")
            }
        }
    }

    private fun publishProgressState(
        entries: List<WatchProgressEntry> = remoteEntriesSnapshot,
        isLoading: Boolean = _state.value.isLoading,
        errorMessage: String? = _state.value.errorMessage,
        hasLoadedRemoteProgress: Boolean = _state.value.hasLoadedRemoteProgress,
    ) {
        val publishedEntries = optimistic.project(entries)
        _state.value = TraktProgressState(
            entries = publishedEntries,
            isLoading = isLoading,
            errorMessage = errorMessage,
            hasLoadedRemoteProgress = hasLoadedRemoteProgress,
        )
    }

    fun applyOptimisticProgress(entry: WatchProgressEntry) {
        if (!isAuthenticated()) return
        val normalizedEntry = entry.normalizedCompletion()
        optimistic.put(normalizedEntry)
        val season = normalizedEntry.seasonNumber
        val episode = normalizedEntry.episodeNumber
        if (normalizedEntry.isCompleted && season != null && episode != null) {
            optimisticallyAddWatchedEpisode(
                contentId = normalizedEntry.parentMetaId,
                season = season,
                episode = episode,
            )
        }
        publishProgressState()
    }

    fun applyOptimisticRemoval(videoId: String) {
        if (!isAuthenticated()) return
        if (videoId.isBlank()) return
        optimistic.remove { it.videoId == videoId }
        remoteEntriesSnapshot = remoteEntriesSnapshot.filterNot { it.videoId == videoId }
        publishProgressState()
    }

    fun applyOptimisticRemoval(
        contentId: String,
        seasonNumber: Int? = null,
        episodeNumber: Int? = null,
    ) {
        if (!isAuthenticated()) return
        val normalizedContentId = contentId.trim()
        if (normalizedContentId.isBlank()) return
        if (!hasCompleteTraktEpisodeContext(seasonNumber, episodeNumber)) return
        val shouldRemove: (WatchProgressEntry) -> Boolean = { entry ->
            entry.matchesTraktRemovalContext(
                contentId = normalizedContentId,
                seasonNumber = seasonNumber,
                episodeNumber = episodeNumber,
            )
        }
        optimistic.remove(shouldRemove)
        remoteEntriesSnapshot = remoteEntriesSnapshot.filterNot(shouldRemove)
        if (seasonNumber != null && episodeNumber != null) {
            optimisticallyRemoveWatchedEpisode(
                contentId = normalizedContentId,
                season = seasonNumber,
                episode = episodeNumber,
            )
        }
        publishProgressState()
    }

    suspend fun removeProgress(
        contentId: String,
        seasonNumber: Int? = null,
        episodeNumber: Int? = null,
    ) {
        val normalizedContentId = contentId.trim()
        if (normalizedContentId.isBlank()) return
        if (!hasCompleteTraktEpisodeContext(seasonNumber, episodeNumber)) return
        val source = authorizedSource() ?: return

        applyOptimisticRemoval(
            contentId = normalizedContentId,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
        )

        val movies = playbackForRemoval(source, episodes = false)
        val episodes = playbackForRemoval(source, episodes = true)
        for (item in movies + episodes) {
            val id = item.id ?: continue
            val media = item.movie ?: item.show
            if (normalizeTraktContentId(media?.ids, media?.title) != normalizedContentId) continue
            val episode = item.episode
            if (item.movie == null && seasonNumber != null &&
                (episode?.season != seasonNumber || episode.number != episodeNumber)
            ) continue
            runCatching { source.deletePlayback(id) }.onFailure { error ->
                if (error is CancellationException) throw error
                warn("Failed to delete Trakt playback $id: ${error.message}")
            }
        }
        refreshNow()
    }

    private suspend fun playbackForRemoval(source: TraktProgressSource, episodes: Boolean) =
        runCatching { source.playback(episodes) }
            .onFailure { if (it is CancellationException) throw it }
            .getOrDefault(emptyList())

    private suspend fun fetchHiddenShowIds(source: TraktProgressSource): Set<String>? {
        val items = source.hiddenShows() ?: return null
        return buildSet {
            for (ids in items) {
                ids.imdb?.takeIf { it.isNotBlank() }?.let { add(it) }
                ids.tmdb?.let { add("tmdb:$it") }
                ids.trakt?.let { add("trakt:$it") }
            }
        }
    }

    private suspend fun fetchPlaybackEntries(source: TraktProgressSource): List<WatchProgressEntry> = coroutineScope {
        val movies = async { source.playback(episodes = false) }
        val episodes = async { source.playback(episodes = true) }
        val moviePlayback = movies.await()
        val episodePlayback = episodes.await()

        val inProgressMovies = moviePlayback.mapIndexedNotNull { index, item ->
            projection.mapPlaybackMovie(item = item, fallbackIndex = index)
        }

        val inProgressEpisodes = episodePlayback.mapIndexedNotNull { index, item ->
            projection.mapPlaybackEpisode(item = item, fallbackIndex = index)
        }

        mergeNewestByVideoId(inProgressMovies + inProgressEpisodes)
    }

    private suspend fun fetchHistoryEntries(source: TraktProgressSource): List<WatchProgressEntry> = coroutineScope {
        val (episodeHistory, movieHistory) = coroutineScope {
            val episodeHistory = async {
                source.episodeHistory(
                    maxPages = if (isAllHistoryWindow()) HISTORY_MAX_PAGES_ALL else HISTORY_MAX_PAGES,
                    cutoffMs = recentWatchCutoffMs(),
                ) ?: error("Trakt episode history request failed")
            }
            val movieHistory = async { recentMovieHistory(source) }
            episodeHistory.await() to movieHistory.await()
        }

        mergeNewestByVideoId(episodeHistory + movieHistory)
    }

    private suspend fun recentMovieHistory(source: TraktProgressSource): List<WatchProgressEntry> {
        val cutoffMs = recentWatchCutoffMs()
        return source.movieHistory(cutoffMs)
            .filter { entry -> cutoffMs == null || entry.lastUpdatedEpochMs >= cutoffMs }
            .distinctBy { entry -> entry.videoId }
    }

    private suspend fun fetchWatchedShowSeedEntries(source: TraktProgressSource, requestId: Long): List<WatchProgressEntry> {
        val useFurthestEpisode = useFurthest()
        val watchedShows = source.watchedShows()
        if (!isLatestRefreshRequest(requestId)) return emptyList()
        showIndex = buildTraktShowIndex(watchedShows)
        return showIndex.fixAmbiguousWatchedShowSeeds(
            watchedShows.mapNotNull { projection.mapWatchedShowSeed(it, useFurthestEpisode) },
        ).sortedByDescending { it.lastUpdatedEpochMs }
    }

    private suspend fun fetchEpisodeProgressEntries(
        source: TraktProgressSource,
        contentId: String,
    ): List<WatchProgressEntry> {
        val pathId = resolveToTraktAcceptedId(source, contentId)
        val seasons = source.watchedSeasons(pathId) ?: return emptyList()
        val completed = mutableListOf<WatchProgressEntry>()
        seasons
            .filter { season -> (season.number ?: 0) > 0 }
            .forEach { season ->
                val seasonNumber = season.number ?: return@forEach
                season.episodes
                    .filter { episode -> (episode.plays ?: 0) > 0 && (episode.number ?: 0) > 0 }
                    .forEach { episode ->
                        val episodeNumber = episode.number ?: return@forEach
                        completed += projection.mapShowProgressEpisode(
                            contentId = contentId,
                            season = seasonNumber,
                            episode = episodeNumber,
                            lastWatchedAt = episode.lastWatchedAt,
                        )
                    }
            }

        val inProgress = fetchPlaybackEntries(source)
            .filter { entry ->
                entry.parentMetaId == contentId &&
                    entry.seasonNumber != null &&
                    entry.episodeNumber != null
            }

        return mergeNewestByVideoId(completed + inProgress)
    }

    private suspend fun resolveToTraktAcceptedId(
        source: TraktProgressSource,
        contentId: String,
    ): String {
        val parsed = parseTraktIds(contentId)
        parsed.imdb?.takeIf { it.isNotBlank() }?.let { return it }
        parsed.trakt?.let { return it.toString() }

        val tmdb = parsed.tmdb
        if (tmdb != null) {
            showIndex.paths["tmdb:$tmdb"]?.let { return it }
            runCatching {
                tmdbToImdb(tmdb, "series")
                    ?: tmdbToImdb(tmdb, "movie")
            }.onFailure { if (it is CancellationException) throw it }.getOrNull()?.takeIf { it.isNotBlank() }?.let { return it }

            val ids = runCatching { source.searchShow(tmdb) }
                .onFailure { if (it is CancellationException) throw it }
                .getOrNull()
            ids?.imdb?.takeIf { it.isNotBlank() }?.let { return it }
            ids?.slug?.takeIf { it.isNotBlank() }?.let { return it }
            ids?.trakt?.let { return it.toString() }
            return "tmdb:$tmdb"
        }

        return contentId
    }

    private fun optimisticallyAddWatchedEpisode(contentId: String, season: Int, episode: Int) {
        showIndex = showIndex.withWatchedEpisode(contentId = contentId, season = season, episode = episode, add = true)
    }

    private fun optimisticallyRemoveWatchedEpisode(contentId: String, season: Int, episode: Int) {
        showIndex = showIndex.withWatchedEpisode(contentId = contentId, season = season, episode = episode, add = false)
    }

    private fun nextRefreshRequestId(): Long {
        refreshRequestId += 1L
        return refreshRequestId
    }

    private fun invalidateInFlightRefreshes() {
        refreshRequestId += 1L
        inFlightRefresh?.cancel()
        inFlightRefresh = null
        metadataHydrationJob?.cancel()
        metadataHydrationJob = null
    }

    private fun isLatestRefreshRequest(requestId: Long): Boolean = refreshRequestId == requestId

    private suspend fun hydrateEntriesFromAddonMeta(
        requestId: Long,
        entries: List<WatchProgressEntry>,
    ) = coroutineScope {
        if (entries.isEmpty()) return@coroutineScope

        val entriesByContent = entries
            .groupBy { entry -> entry.parentMetaType to entry.parentMetaId }
            .entries
            .take(METADATA_HYDRATION_LIMIT)

        val semaphore = Semaphore(METADATA_FETCH_CONCURRENCY)
        val results = Channel<TraktMetadataHydrationResult>(Channel.UNLIMITED)
        entriesByContent.forEach { (key, contentEntries) ->
            launch {
                val (metaType, metaId) = key
                val meta = semaphore.withPermit {
                    fetchAddonMetaForHydration(
                        metaType = metaType,
                        metaId = metaId,
                    )
                }
                results.send(
                    TraktMetadataHydrationResult(
                        entries = contentEntries,
                        meta = meta,
                    ),
                )
            }
        }

        repeat(entriesByContent.size) {
            val result = results.receive()
            if (!isLatestRefreshRequest(requestId)) {
                throw CancellationException("Superseded Trakt metadata hydration request $requestId")
            }
            val meta = result.meta ?: return@repeat
            val hydrated = hydrateEntriesWithAddonMeta(
                entries = result.entries,
                meta = meta,
            )
            if (hydrated.isEmpty()) return@repeat

            val hydratedByVideoId = hydrated.associateBy { entry -> entry.videoId }
            val remoteVideoIds = remoteEntriesSnapshot.mapTo(mutableSetOf()) { entry -> entry.videoId }
            val remoteHydrated = hydrated.filter { entry -> entry.videoId in remoteVideoIds }
            var changed = false
            if (remoteHydrated.isNotEmpty()) {
                val merged = mergeEntriesPreferRichMetadata(
                    current = remoteEntriesSnapshot,
                    hydrated = remoteHydrated,
                )
                if (merged != remoteEntriesSnapshot) {
                    remoteEntriesSnapshot = merged
                    changed = true
                }
            }

            if (optimistic.hydrate(hydratedByVideoId)) changed = true

            if (changed) {
                publishProgressState(
                    isLoading = false,
                    errorMessage = null,
                )
            }
        }
        results.close()
    }

    private suspend fun fetchAddonMetaForHydration(
        metaType: String,
        metaId: String,
    ): MetaDetails? {
        val normalizedType = when (metaType.lowercase()) {
            "movie", "film" -> "movie"
            else -> "series"
        }
        return try {
            withTimeoutOrNull(METADATA_FETCH_TIMEOUT_MS) {
                fetchMeta(normalizedType, metaId)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Throwable) {
            null
        }
    }

    private suspend fun hydrateEntriesWithAddonMeta(
        entries: List<WatchProgressEntry>,
        meta: MetaDetails,
    ): List<WatchProgressEntry> =
        entries.map { entry ->
            var resolvedSeason = entry.seasonNumber
            var resolvedEpisode = entry.episodeNumber

            val episode = if (resolvedSeason != null && resolvedEpisode != null) {
                val directMatch = meta.videos.firstOrNull { video ->
                    video.season == resolvedSeason && video.episode == resolvedEpisode
                }
                if (directMatch != null) {
                    directMatch
                } else {
                    val remapped = runCatching {
                        resolveEpisode(entry.parentMetaId, resolvedSeason, resolvedEpisode, entry.episodeTitle)
                    }.onFailure { error ->
                        if (error is CancellationException) throw error
                    }.getOrNull()
                    if (remapped != null) {
                        resolvedSeason = remapped.season
                        resolvedEpisode = remapped.episode
                        meta.videos.firstOrNull { video ->
                            video.season == remapped.season && video.episode == remapped.episode
                        }
                    } else {
                        null
                    }
                }
            } else {
                null
            }

            entry.copy(
                title = entry.title.takeIf { it.isNotBlank() } ?: meta.name,
                logo = entry.logo?.takeIf(String::isNotBlank) ?: meta.logo,
                poster = entry.poster?.takeIf(String::isNotBlank) ?: meta.poster,
                background = entry.background?.takeIf(String::isNotBlank) ?: meta.background,
                seasonNumber = if (entry.isCompleted) entry.seasonNumber else (resolvedSeason ?: entry.seasonNumber),
                episodeNumber = if (entry.isCompleted) entry.episodeNumber else (resolvedEpisode ?: entry.episodeNumber),
                episodeTitle = entry.episodeTitle?.takeIf(String::isNotBlank) ?: episode?.title,
                episodeThumbnail = entry.episodeThumbnail?.takeIf(String::isNotBlank) ?: episode?.thumbnail,
                pauseDescription = entry.pauseDescription?.takeIf(String::isNotBlank)
                    ?: episode?.overview?.takeIf(String::isNotBlank)
                    ?: meta.description?.takeIf(String::isNotBlank),
            )
        }

    private fun recentWatchCutoffMs(): Long? = traktWatchCutoff(
        historyDays(),
        now(),
    )

    private fun isAllHistoryWindow(): Boolean =
        normalizeTraktContinueWatchingDaysCap(
            historyDays(),
        ) == TRAKT_CONTINUE_WATCHING_DAYS_CAP_ALL

}
