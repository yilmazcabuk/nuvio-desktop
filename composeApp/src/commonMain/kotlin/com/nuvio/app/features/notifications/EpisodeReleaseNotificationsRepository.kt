package com.nuvio.app.features.notifications

import co.touchlab.kermit.Logger
import com.nuvio.app.core.deeplink.buildMetaDeepLinkUrl
import com.nuvio.app.core.time.parseEpisodeReleaseLocalDate
import com.nuvio.app.features.calendar.CalendarRepository
import com.nuvio.app.features.calendar.CalendarSeries
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.watchprogress.CurrentDateProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.concurrent.Volatile
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.getString
import kotlinx.serialization.json.Json

object EpisodeReleaseNotificationsRepository {
    private val log = Logger.withTag("EpisodeReleaseNotifications")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _uiState = MutableStateFlow(EpisodeReleaseNotificationsUiState())
    val uiState: StateFlow<EpisodeReleaseNotificationsUiState> = _uiState.asStateFlow()

    @Volatile
    private var hasLoaded = false
    private val scheduler = EpisodeNotificationScheduler(
        enabled = { _uiState.value.isEnabled },
        authorized = {
            runCatching { EpisodeReleaseNotificationPlatform.notificationsAuthorized() }
                .onFailure { log.w { "Failed to refresh episode release notification permission: ${it.message}" } }
                .getOrDefault(false)
        },
        upcoming = {
            CalendarRepository.ensureSourcesLoaded()
            buildUpcomingRequests(CalendarRepository.series.first())
        },
        schedule = { requests ->
            runCatching { EpisodeReleaseNotificationPlatform.scheduleEpisodeReleaseNotifications(requests) }
                .onFailure { error -> log.e(error) { "Failed to schedule episode release notifications" } }
                .isSuccess
        },
        cancel = {
            runCatching { EpisodeReleaseNotificationPlatform.clearScheduledEpisodeReleaseNotifications() }
                .onFailure { log.w { "Failed to clear scheduled episode release notifications: ${it.message}" } }
        },
    )

    init {
        scope.launch {
            _uiState.map { it.isEnabled }.distinctUntilChanged().collectLatest { enabled ->
                if (!enabled) return@collectLatest
                coroutineScope {
                    launch { CalendarRepository.refreshOnTargetChanges() }
                    CalendarRepository.completedRefreshes.collect { refreshScheduledNotifications() }
                }
            }
        }
    }

    fun ensureLoaded() {
        if (hasLoaded) return
        loadFromDisk()
        scope.launch {
            syncAuthorizationState(refreshIfEnabled = true)
        }
    }

    fun onProfileChanged() {
        loadFromDisk()
        scope.launch {
            syncAuthorizationState(refreshIfEnabled = true)
        }
    }

    fun clearLocalState() {
        hasLoaded = false
        _uiState.value = EpisodeReleaseNotificationsUiState()
        scope.launch {
            clearScheduledNotifications()
        }
    }

    internal fun applyFromSyncEnabled(enabled: Boolean) {
        ensureLoaded()
        if (_uiState.value.isEnabled == enabled) return

        _uiState.value = _uiState.value.copy(
            isEnabled = enabled,
            isLoading = false,
            errorMessage = null,
        )
        persist()

        scope.launch {
            refreshScheduledNotifications()
        }
    }

    fun setEnabled(enabled: Boolean) {
        ensureLoaded()
        scope.launch {
            if (!enabled) {
                clearScheduledNotifications()
                _uiState.value = _uiState.value.copy(
                    isEnabled = false,
                    isLoading = false,
                    errorMessage = null,
                )
                persist()
                return@launch
            }

            _uiState.value = _uiState.value.copy(
                isLoading = true,
                errorMessage = null,
            )

            val granted = runCatching { EpisodeReleaseNotificationPlatform.requestAuthorization() }
                .onFailure { error ->
                    log.e(error) { "Failed to request episode release notification permission" }
                }
                .getOrDefault(false)

            if (!granted) {
                _uiState.value = _uiState.value.copy(
                    isEnabled = false,
                    isLoading = false,
                    permissionGranted = false,
                    errorMessage = getString(Res.string.settings_notifications_permission_disabled),
                )
                persist()
                return@launch
            }

            _uiState.value = _uiState.value.copy(
                isEnabled = true,
                isLoading = false,
                permissionGranted = true,
                errorMessage = null,
            )
            persist()
            refreshScheduledNotifications()
        }
    }

    fun refreshAsync() {
        ensureLoaded()
        scope.launch {
            refreshScheduledNotifications()
        }
    }

    private fun loadFromDisk() {
        hasLoaded = true
        scheduler.invalidate()

        val payload = EpisodeReleaseNotificationsStorage.loadPayload().orEmpty().trim()
        val stored = payload.takeIf { it.isNotEmpty() }
            ?.let { rawPayload ->
                runCatching {
                    json.decodeFromString<StoredEpisodeReleaseNotificationsPayload>(rawPayload)
                }.onFailure { error ->
                    log.w { "Failed to decode episode release notifications payload: ${error.message}" }
                }.getOrNull()
            }

        _uiState.value = EpisodeReleaseNotificationsUiState(
            isEnabled = stored?.enabled ?: false,
            permissionGranted = false,
            errorMessage = null,
        )
    }

    private fun persist() {
        EpisodeReleaseNotificationsStorage.savePayload(
            json.encodeToString(
                StoredEpisodeReleaseNotificationsPayload(enabled = _uiState.value.isEnabled),
            ),
        )
    }

    private suspend fun syncAuthorizationState(refreshIfEnabled: Boolean) {
        val granted = runCatching { EpisodeReleaseNotificationPlatform.notificationsAuthorized() }
            .onFailure { error ->
                log.w { "Failed to read episode release notification permission: ${error.message}" }
            }
            .getOrDefault(false)

        _uiState.value = _uiState.value.copy(
            permissionGranted = granted,
            errorMessage = when {
                _uiState.value.isEnabled && !granted -> runBlocking { getString(Res.string.settings_notifications_permission_disabled) }
                else -> _uiState.value.errorMessage
            },
        )

        if (refreshIfEnabled && _uiState.value.isEnabled) {
            refreshScheduledNotifications()
        }
    }

    private suspend fun refreshScheduledNotifications() {
        val state = scheduler.refresh() ?: return
        _uiState.value = _uiState.value.copy(
            isLoading = false,
            permissionGranted = state.granted,
            errorMessage = if (state.enabled && !state.granted) {
                getString(Res.string.settings_notifications_permission_disabled)
            } else null,
        )
    }

    private suspend fun clearScheduledNotifications() = scheduler.clear()

    private fun buildUpcomingRequests(series: List<CalendarSeries>): List<EpisodeReleaseNotificationRequest> {
        val episodes = series.asSequence().flatMap { show ->
            show.episodes.asSequence().mapNotNull { episode ->
                val date = parseEpisodeReleaseLocalDate(episode.released) ?: return@mapNotNull null
                ReleaseEpisode(
                    contentType = show.contentType,
                    contentId = show.contentId,
                    showName = show.name.ifBlank { show.contentId },
                    episodeId = episode.videoId,
                    season = episode.season,
                    episode = episode.episode,
                    title = episode.title,
                    releaseDateIso = date,
                    backdrop = show.background ?: episode.thumbnail ?: show.poster,
                )
            }
        }
        return upcomingEpisodeAlerts(ProfileRepository.activeProfileId, CurrentDateProvider.todayIsoDate(), episodes)
            .map { (id, episode) ->
                EpisodeReleaseNotificationRequest(
                    requestId = id,
                    notificationTitle = episode.showName,
                    notificationBody = buildEpisodeReleaseNotificationBody(episode.season, episode.episode, episode.title),
                    releaseDateIso = episode.releaseDateIso,
                    deepLinkUrl = buildMetaDeepLinkUrl(type = episode.contentType, id = episode.contentId),
                    backdropUrl = episode.backdrop,
                )
            }
    }
}
