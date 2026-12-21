package com.nuvio.app.features.calendar

import com.nuvio.app.features.library.LibraryItem
import com.nuvio.app.features.watched.WatchedItem
import com.nuvio.app.features.watchprogress.WatchProgressEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

private const val TARGETS_SHARE_TIMEOUT_MS = 5_000L
private const val REFRESH_DEBOUNCE_MS = 500L

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class ObserveCalendar(
    private val scope: CoroutineScope,
    private val syncScope: Flow<CalendarScope>,
    library: Flow<List<LibraryItem>>,
    progress: Flow<List<WatchProgressEntry>>,
    watchedItems: Flow<List<WatchedItem>>,
    upcoming: Flow<Set<String>>,
    siblings: () -> Map<String, Set<String>>,
    isDropped: (String) -> Boolean,
    currentYear: () -> Int,
    nowMs: () -> Long,
    releaseTime: (String) -> Long?,
    private val readSnapshot: (Int) -> CalendarSnapshot,
    private val persist: (Int, CalendarSnapshot) -> Unit,
    pull: suspend (Int, String?) -> List<CalendarRemoteSeries>,
    push: suspend (Int, List<CalendarSeries>) -> Unit,
    refreshSchedules: RefreshCalendarSchedules<EpisodeScheduleResult>,
    onSyncFailure: suspend (String, Exception) -> Unit,
    reportError: (Throwable) -> Unit,
) {
    private data class Loaded(val profileId: Int, val snapshot: CalendarSnapshot)
    private data class PendingRefresh(val all: Boolean = false, val ids: Set<String> = emptySet())

    private val loadMutex = Mutex()
    private val loaded = MutableStateFlow<Loaded?>(null)
    private val requests = Channel<Unit>(Channel.CONFLATED)
    private val pendingRefresh = MutableStateFlow(PendingRefresh())

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()
    private val _completedRefreshes = MutableStateFlow(0)
    val completedRefreshes: StateFlow<Int> = _completedRefreshes.asStateFlow()

    val premiereTargets: Flow<List<CalendarTarget>> = combine(
        library.distinctUntilChanged(),
        progress
            .map { state ->
                state.mapTo(HashSet()) { it.parentMetaId } to
                    state.mapNotNullTo(HashSet()) { videoSeriesId(it.videoId) }
            }
            .distinctUntilChanged(),
        watchedItems
            .map { state -> state.asSequence().filter { it.season != null }.mapTo(HashSet()) { it.id } }
            .distinctUntilChanged(),
    ) { library, (progressContentIds, progressSeriesIds), watchedContentIds ->
        calendarPremiereCandidates(
            library = library,
            progressContentIds = progressContentIds,
            progressSeriesIds = progressSeriesIds,
            watchedContentIds = watchedContentIds,
            siblings = siblings(),
            isDropped = isDropped,
            currentYear = currentYear(),
        )
    }.distinctUntilChanged()
        .shareIn(scope, SharingStarted.WhileSubscribed(TARGETS_SHARE_TIMEOUT_MS), replay = 1)

    private val snapshots: Flow<CalendarSnapshot> = syncScope.flatMapLatest { current ->
        flow {
            ensureLoaded(current.profileId)
            emitAll(loaded.mapNotNull { state -> state?.takeIf { it.profileId == current.profileId }?.snapshot })
        }
    }

    private val upcomingIds: Flow<Set<String>> = combine(
        snapshots.map { snapshot ->
            val nowMs = nowMs()
            snapshot.series.asSequence()
                .filter { series ->
                    series.episodes.any { episode -> (releaseTime(episode.released) ?: 0L) > nowMs }
                }
                .mapTo(HashSet()) { it.contentId }
        },
        upcoming,
    ) { stored, continueWatching -> stored + continueWatching }
        .distinctUntilChanged()

    val targets: Flow<List<CalendarTarget>> = combine(
        library.distinctUntilChanged(),
        progress.distinctUntilChanged(),
        watchedItems.distinctUntilChanged(),
        premiereTargets,
        upcomingIds,
    ) { library, progress, watched, premieres, upcoming ->
        val siblings = siblings()
        val followed = calendarTargets(
            library,
            progress,
            nowMs(),
            isDropped,
            watched,
            siblings,
            upcoming,
        )
        val followedIds = followed.flatMapTo(HashSet()) { siblings.validSiblingIds(it.contentId) }
        followed + premieres.filter { premiere ->
            siblings.validSiblingIds(premiere.contentId).none { it in followedIds }
        }
    }.distinctUntilChanged()
        .shareIn(scope, SharingStarted.WhileSubscribed(TARGETS_SHARE_TIMEOUT_MS), replay = 1)

    val series: Flow<List<CalendarSeries>> = combine(snapshots, targets) { snapshot, targets ->
        val byId = snapshot.series.associateBy { it.contentId }
        targets.mapNotNull { byId[it.contentId] }
    }.distinctUntilChanged()

    val premieres: Flow<List<CalendarSeries>> = combine(snapshots, premiereTargets) { snapshot, candidates ->
        val byId = snapshot.series.associateBy { it.contentId }
        candidates.mapNotNull { byId[it.contentId] }
    }.distinctUntilChanged()

    val premiereRefreshIds: Flow<Set<String>> = combine(snapshots, premiereTargets) { snapshot, candidates ->
        val byId = snapshot.series.associateBy { it.contentId }
        val nowMs = nowMs()
        candidates.asSequence()
            .filter { target ->
                needsPremiereCheck(byId[target.contentId], nowMs, releaseTime) &&
                    isCalendarDue(byId[target.contentId], snapshot.retries[target.contentId]?.retryAt, nowMs)
            }
            .mapTo(HashSet()) { it.contentId }
    }.distinctUntilChanged()

    private val calendarSync = SyncCalendar(
        currentScope = { syncScope.first() },
        targets = { targets.first() },
        ensureLoaded = ::ensureLoaded,
        save = ::save,
        pull = pull,
        push = push,
        refreshSchedules = refreshSchedules,
        releaseTime = releaseTime,
        nowMs = nowMs,
        onRefreshing = { _isRefreshing.value = true },
        onSyncFailure = onSyncFailure,
    )

    init {
        scope.launch {
            for (request in requests) {
                val pending = pendingRefresh.getAndUpdate { PendingRefresh() }
                val only = if (pending.all) null else pending.ids
                if (only != null && only.isEmpty()) continue
                try {
                    calendarSync.refresh(only)
                } catch (error: CancellationException) {
                    currentCoroutineContext().ensureActive()
                    reportError(error)
                } catch (error: Exception) {
                    reportError(error)
                } finally {
                    _isRefreshing.value = false
                    _completedRefreshes.value += 1
                }
            }
        }
    }

    fun refresh() {
        pendingRefresh.update { it.copy(all = true) }
        requests.trySend(Unit)
    }

    fun refresh(only: Set<String>) {
        if (only.isEmpty()) return
        pendingRefresh.update { it.copy(ids = it.ids + only) }
        requests.trySend(Unit)
    }

    suspend fun refreshOnTargetChanges() {
        targets
            .map { list -> list.mapTo(HashSet()) { it.contentId } }
            .distinctUntilChanged()
            .debounce(REFRESH_DEBOUNCE_MS)
            .collect { refresh() }
    }

    fun clearLocalState() {
        loaded.value = null
    }

    suspend fun expireAll() {
        val current = withTimeoutOrNull(SyncCalendar.SOURCE_WAIT_MS) { syncScope.first() } ?: return
        val snapshot = ensureLoaded(current.profileId)
        save(
            current.profileId,
            snapshot.copy(series = snapshot.series.map { it.copy(nextRefreshAt = 0L) }, retries = emptyMap()),
        )
    }

    private suspend fun ensureLoaded(profileId: Int): CalendarSnapshot = loadMutex.withLock {
        loaded.value?.takeIf { it.profileId == profileId }?.snapshot
            ?: readSnapshot(profileId).also { loaded.value = Loaded(profileId, it) }
    }

    private suspend fun save(profileId: Int, snapshot: CalendarSnapshot) {
        val changed = loadMutex.withLock {
            val previous = loaded.value
            if (previous == null || previous.profileId != profileId || previous.snapshot == snapshot) {
                false
            } else {
                loaded.value = Loaded(profileId, snapshot)
                true
            }
        }
        if (changed) persist(profileId, snapshot)
    }
}
