package com.nuvio.app.features.calendar

import co.touchlab.kermit.Logger
import com.nuvio.app.core.auth.AuthRepository
import com.nuvio.app.core.auth.AuthState
import com.nuvio.app.core.time.EpisodeReleaseDatePlatform
import com.nuvio.app.core.time.parseEpisodeReleaseEpochMs
import com.nuvio.app.features.library.LibraryRepository
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.watched.WatchedRepository
import com.nuvio.app.features.watchprogress.ContinueWatchingEnrichmentCache
import com.nuvio.app.features.watchprogress.ContinueWatchingPreferencesRepository
import com.nuvio.app.features.watchprogress.CurrentDateProvider
import com.nuvio.app.features.watchprogress.WatchProgressRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.json.Json

private const val TARGETS_SHARE_TIMEOUT_MS = 5_000L

object CalendarRepository {
    private val log = Logger.withTag("Calendar")
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val viewModeUpdates = MutableSharedFlow<CalendarViewMode>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val viewModeChanges: Flow<CalendarViewMode> = viewModeUpdates.asSharedFlow()

    private val syncScope: Flow<CalendarScope> = combine(
        AuthRepository.state,
        ProfileRepository.state.map { it.activeProfile?.profileIndex ?: ProfileRepository.activeProfileId },
    ) { auth, profileId ->
        when (auth) {
            AuthState.Loading -> null
            AuthState.Unauthenticated -> CalendarScope(profileId, account = false)
            is AuthState.Authenticated -> CalendarScope(profileId, account = !auth.isAnonymous)
        }
    }.filterNotNull().distinctUntilChanged()

    private val calendar = ObserveCalendar(
        scope = scope,
        syncScope = syncScope,
        library = LibraryRepository.uiState.map { it.items },
        progress = WatchProgressRepository.uiState.map { it.entries },
        watchedItems = WatchedRepository.uiState.map { it.items },
        upcoming = combine(
            syncScope,
            WatchProgressRepository.activeSourceState,
            ContinueWatchingEnrichmentCache.generation,
            ContinueWatchingEnrichmentCache.savedVersion,
        ) { current, source, _, _ ->
            ContinueWatchingEnrichmentCache.getNextUpSnapshot(current.profileId, source).asSequence()
                .filterNot { it.hasAired }
                .mapTo(HashSet()) { it.contentId }
        },
        siblings = WatchProgressRepository::showIdSiblings,
        isDropped = WatchProgressRepository::isDroppedShow,
        currentYear = { CurrentDateProvider.todayIsoDate().take(4).toIntOrNull() ?: 0 },
        nowMs = EpisodeReleaseDatePlatform::nowEpochMs,
        releaseTime = ::parseEpisodeReleaseEpochMs,
        readSnapshot = ::readSnapshot,
        persist = { profileId, snapshot ->
            CalendarStorage.savePayload(profileId, json.encodeToString(StoredCalendarSnapshot.serializer(), snapshot.stored()))
        },
        pull = CalendarSync::pull,
        push = CalendarSync::push,
        refreshSchedules = RefreshCalendarSchedules(::fetchEpisodeSchedule),
        onSyncFailure = ::onSyncFailure,
        reportError = { error -> log.w { "Calendar refresh failed: ${error.message}" } },
    )

    val targets = calendar.targets
    val premiereTargets = calendar.premiereTargets
    val series = calendar.series
    val premieres = calendar.premieres
    val premiereRefreshIds = calendar.premiereRefreshIds
    val isRefreshing = calendar.isRefreshing
    val completedRefreshes = calendar.completedRefreshes

    private val artwork: Flow<CalendarArtwork> = ContinueWatchingPreferencesRepository.uiState
        .map { CalendarArtwork(blurUnwatchedEpisodes = it.blurNextUp, useEpisodeThumbnails = it.useEpisodeThumbnails) }
        .distinctUntilChanged()

    private val watched: Flow<CalendarWatched> = combine(
        WatchedRepository.uiState.map { it.watchedKeys }.distinctUntilChanged(),
        WatchProgressRepository.uiState.map { it.entries }.distinctUntilChanged(),
    ) { watchedKeys, entries -> CalendarWatched(watchedKeys, completedCalendarEpisodes(entries)) }

    val uiState: StateFlow<CalendarUiState> = combine(
        series,
        isRefreshing,
        completedRefreshes,
        artwork,
        watched,
    ) { series, refreshing, completed, artwork, watched ->
        buildCalendarUiState(series, calendarToday(), refreshing, completed > 0, artwork, watched::contains)
    }.distinctUntilChanged()
        .stateIn(
            scope,
            SharingStarted.WhileSubscribed(TARGETS_SHARE_TIMEOUT_MS),
            buildCalendarUiState(emptyList(), calendarToday(), isRefreshing = false, hasRefreshed = false),
        )

    fun ensureSourcesLoaded() {
        LibraryRepository.ensureLoaded()
        WatchProgressRepository.ensureLoaded()
        WatchedRepository.ensureLoaded()
        ContinueWatchingPreferencesRepository.ensureLoaded()
    }

    fun viewMode(): CalendarViewMode =
        CalendarViewMode.entries.firstOrNull { it.name == CalendarStorage.loadViewMode() } ?: CalendarViewMode.MONTH

    fun setViewMode(mode: CalendarViewMode) {
        CalendarStorage.saveViewMode(mode.name)
        viewModeUpdates.tryEmit(mode)
    }

    fun toggleViewMode(): CalendarViewMode {
        val mode = if (viewMode() == CalendarViewMode.MONTH) CalendarViewMode.AGENDA else CalendarViewMode.MONTH
        setViewMode(mode)
        return mode
    }

    fun refresh() = calendar.refresh()
    fun refresh(only: Set<String>) = calendar.refresh(only)
    suspend fun refreshOnTargetChanges() = calendar.refreshOnTargetChanges()
    fun clearLocalState() = calendar.clearLocalState()
    suspend fun expireAll() = calendar.expireAll()

    private suspend fun onSyncFailure(action: String, error: Exception) {
        log.w { "Calendar $action failed: ${error.message}" }
        AuthRepository.signOutIfSessionInvalid(error, "Calendar")
    }

    private fun readSnapshot(profileId: Int): CalendarSnapshot {
        val payload = CalendarStorage.loadPayload(profileId) ?: return CalendarSnapshot()
        return try {
            json.decodeFromString(StoredCalendarSnapshot.serializer(), payload).snapshot()
        } catch (error: Exception) {
            log.w { "Calendar snapshot unreadable: ${error.message}" }
            CalendarSnapshot()
        }
    }
}
