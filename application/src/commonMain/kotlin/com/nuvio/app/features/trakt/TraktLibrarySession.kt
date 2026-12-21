package com.nuvio.app.features.trakt

import com.nuvio.app.features.library.LibraryItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.selects.select

private const val LIST_FETCH_CONCURRENCY = 3
const val TRAKT_LIBRARY_PAGE_LIMIT = 1_000
private const val SNAPSHOT_CACHE_TTL_MS = 60_000L
private const val LIST_TABS_CACHE_TTL_MS = 60_000L
private const val FORCE_REFRESH_DEDUP_MS = 10_000L

data class TraktLibraryPage(
    val items: List<LibraryItem>,
    val received: Int,
    val pageCount: Int?,
)

interface TraktLibrarySource {
    suspend fun personalLists(): List<TraktLibraryList>
    suspend fun page(tab: TraktLibraryList?, movies: Boolean, number: Int): TraktLibraryPage
    suspend fun change(item: LibraryItem, change: TraktLibraryChange)
}

interface TraktLibraryCache {
    fun load(): TraktLibraryState?
    fun save(state: TraktLibraryState)
    fun clear()
}

class TraktLibrarySession(
    private val scope: CoroutineScope,
    private val now: () -> Long,
    private val cache: TraktLibraryCache,
    private val isAuthenticated: () -> Boolean,
    private val authorizedSource: suspend () -> TraktLibrarySource?,
    private val watchlistTitle: suspend () -> String,
    private val loadError: suspend (Throwable) -> String,
    private val warn: (String, Throwable) -> Unit,
) {
    private var generation = 0L
    private val _state = MutableStateFlow(TraktLibraryState())
    val state: StateFlow<TraktLibraryState> = _state.asStateFlow()

    private var hasLoaded = false
    private val refreshJobMutex = Mutex()
    private val refreshMutex = Mutex()
    private var refreshJob: Job? = null
    private var lastRefreshAtMs: Long = 0L
    private var lastListTabsRefreshAtMs: Long = 0L

    fun ensureLoaded() {
        if (hasLoaded) return
        hasLoaded = true
        cache.load()?.let { _state.value = it }
    }

    fun preloadListTabsAsync() {
        if (!isAuthenticated()) return
        if (_state.value.listTabs.isNotEmpty()) return
        val request = generation
        scope.launch {
            runCatching { preloadListTabs(request) }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                    warn("Failed to preload Trakt list tabs", error)
                }
        }
    }

    fun onProfileChanged() {
        reset()
        ensureLoaded()
    }

    private fun reset() {
        generation++
        refreshJob?.cancel()
        refreshJob = null
        hasLoaded = false
        lastRefreshAtMs = 0L
        lastListTabsRefreshAtMs = 0L
        _state.value = TraktLibraryState()
    }

    fun clearLocalState() {
        reset()
        cache.clear()
    }

    fun currentListTabs(): List<TraktLibraryList> = _state.value.listTabs

    fun isInAnyList(itemId: String, itemType: String): Boolean {
        val key = traktLibraryKey(itemId, itemType)
        return _state.value.membershipByContent[key].orEmpty().isNotEmpty()
    }

    suspend fun refreshNow() {
        refresh(force = true)
    }

    suspend fun ensureFresh() {
        refresh(force = false)
    }

    private suspend fun preloadListTabs(request: Long) {
        if (generation != request) return
        ensureLoaded()
        refreshMutex.withLock {
            if (_state.value.listTabs.isNotEmpty()) return

            val source = authorizedSource() ?: return
            val tabs = fetchListTabs(source)
            if (generation != request) return
            _state.value = _state.value.copy(
                listTabs = tabs,
                errorMessage = null,
            )
            lastListTabsRefreshAtMs = now()
        }
    }

    private suspend fun refresh(force: Boolean) {
        ensureLoaded()
        val request = generation
        val job = refreshJobMutex.withLock {
            if (generation != request) return
            val runningRefresh = refreshJob?.takeIf(Job::isActive)
            if (runningRefresh != null) {
                // Automatic callers must not queue behind an already running request: while the
                // network is unavailable the request can stay suspended and every queued waiter
                // would be retained, eventually exhausting the heap.
                if (!force) return
                runningRefresh
            } else {
                scope.launch { refreshOnce(force, request) }.also { refreshJob = it }
            }
        }
        job.join()
    }

    private suspend fun refreshOnce(force: Boolean, request: Long) {
        refreshMutex.withLock {
            val now = this.now()
            val current = _state.value
            val cacheWindowMs = if (force) FORCE_REFRESH_DEDUP_MS else SNAPSHOT_CACHE_TTL_MS
            if (
                current.hasLoaded &&
                current.errorMessage == null &&
                now - lastRefreshAtMs <= cacheWindowMs
            ) {
                return
            }

            val source = authorizedSource()
            if (generation != request) return
            if (source == null) {
                _state.value = TraktLibraryState()
                lastRefreshAtMs = 0L
                lastListTabsRefreshAtMs = 0L
                return
            }

            _state.value = current.copy(isLoading = true, errorMessage = null)

            val result = runCatching {
                fetchSnapshot(source, request) { partialState ->
                    if (generation != request) return@fetchSnapshot
                    _state.value = partialState.copy(
                        isLoading = true,
                        hasLoaded = true,
                        errorMessage = null,
                    )
                }
            }
            if (generation != request) return
            result.exceptionOrNull()?.let { error ->
                if (error is CancellationException) throw error
                warn("Failed to refresh Trakt library", error)
                val message = loadError(error)
                if (generation != request) return
                _state.value = _state.value.copy(
                    isLoading = false,
                    hasLoaded = true,
                    errorMessage = message,
                )
                return
            }

            val snapshot = result.getOrThrow()
            _state.value = snapshot.copy(
                isLoading = false,
                hasLoaded = true,
                errorMessage = null,
            )
            cache.save(_state.value)
            lastRefreshAtMs = now
        }
    }

    suspend fun membership(item: LibraryItem): Map<String, Boolean> {
        ensureLoaded()
        if (isAuthenticated()) ensureFresh()
        return _state.value.membershipFor(item)
    }

    suspend fun applyMembershipChanges(item: LibraryItem, desired: Map<String, Boolean>) {
        ensureLoaded()
        val request = generation
        val source = authorizedSource() ?: return
        ensureFresh()
        val current = membership(item)
        if (request != generation) return
        val previousState = _state.value
        val optimistic = applyOptimisticMembershipChanges(previousState, item, desired, now)
        _state.value = optimistic
        try {
            for (change in traktLibraryChanges(current, desired)) {
                if (request != generation) return
                source.change(item, change)
            }
        } catch (error: Throwable) {
            if (request == generation) _state.compareAndSet(optimistic, previousState)
            throw error
        }
    }

    private suspend fun fetchListTabs(source: TraktLibrarySource): List<TraktLibraryList> =
        listOf(traktWatchlist(watchlistTitle())) + source.personalLists()

    private suspend fun fetchSnapshot(
        source: TraktLibrarySource,
        request: Long,
        onPartialState: ((TraktLibraryState) -> Unit)? = null,
    ): TraktLibraryState {
        val now = this.now()
        val cachedTabs = _state.value.listTabs
        val allTabs = if (
            cachedTabs.isNotEmpty() &&
            now - lastListTabsRefreshAtMs <= LIST_TABS_CACHE_TTL_MS
        ) {
            cachedTabs
        } else {
            fetchListTabs(source).also {
                if (request == generation) lastListTabsRefreshAtMs = now
            }
        }

        val entriesByList = fetchEntriesByList(
            source = source,
            allTabs = allTabs,
            onProgress = onPartialState?.let { emitPartial ->
                { partialEntriesByList ->
                    emitPartial(
                        buildTraktLibrary(
                            listTabs = allTabs,
                            entriesByList = partialEntriesByList,
                        ),
                    )
                }
            },
        )

        return buildTraktLibrary(
            listTabs = allTabs,
            entriesByList = entriesByList,
        )
    }

    private suspend fun fetchEntriesByList(
        source: TraktLibrarySource,
        allTabs: List<TraktLibraryList>,
        onProgress: ((Map<String, List<LibraryItem>>) -> Unit)? = null,
    ): Map<String, List<LibraryItem>> = coroutineScope {
        val entriesByList = linkedMapOf<String, List<LibraryItem>>()
        allTabs.forEach { tab ->
            entriesByList[tab.key] = emptyList()
        }
        val listSemaphore = Semaphore(LIST_FETCH_CONCURRENCY)
        val personalTabs = allTabs.filter { !it.isWatchlist }

        val watchlistDeferred = async {
            listSemaphore.withPermit {
                fetchItems(source, null)
            }
        }
        val personalEntries = personalTabs.associate { tab ->
            tab.key to async {
                val listId = tab.pathId.orEmpty()
                if (listId.isBlank()) {
                    emptyList()
                } else {
                    listSemaphore.withPermit {
                        fetchItems(source, tab)
                    }
                }
            }
        }

        entriesByList[TRAKT_WATCHLIST_KEY] = watchlistDeferred.await()
        onProgress?.invoke(entriesByList.toMap())

        val pendingEntries = personalEntries.toMutableMap()
        while (pendingEntries.isNotEmpty()) {
            val (listKey, listItems) = select<Pair<String, List<LibraryItem>>> {
                pendingEntries.forEach { (key, deferred) ->
                    deferred.onAwait { key to it }
                }
            }
            entriesByList[listKey] = listItems
            pendingEntries.remove(listKey)
            onProgress?.invoke(entriesByList.toMap())
        }

        entriesByList.toMap()
    }

    private suspend fun fetchItems(
        source: TraktLibrarySource,
        tab: TraktLibraryList?,
    ): List<LibraryItem> = coroutineScope {
        val movies = async { fetchPages(source, tab, movies = true) }
        val shows = async { fetchPages(source, tab, movies = false) }
        orderTraktLibraryItems(movies.await() + shows.await(), watchlist = tab == null)
    }

    private suspend fun fetchPages(
        source: TraktLibrarySource,
        tab: TraktLibraryList?,
        movies: Boolean,
    ): List<LibraryItem> {
        val items = mutableListOf<LibraryItem>()
        var number = 1
        while (true) {
            val page = source.page(tab, movies, number)
            items += page.items
            if (number >= (page.pageCount ?: number) || page.received < TRAKT_LIBRARY_PAGE_LIMIT) return items
            number++
        }
    }
}
