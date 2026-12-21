package com.nuvio.app.features.notifications

import kotlin.concurrent.Volatile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

data class EpisodeReleaseNotificationsUiState(
    val isEnabled: Boolean = false,
    val isLoading: Boolean = false,
    val permissionGranted: Boolean = false,
    val errorMessage: String? = null,
)

class ManageReleaseNotifications<T>(
    private val scope: CoroutineScope,
    private val load: () -> Boolean,
    private val save: (Boolean) -> Unit,
    private val permissionDenied: suspend () -> String,
    private val watchCalendar: suspend () -> Unit,
    private val completedRefreshes: () -> StateFlow<Int>,
    private val request: suspend () -> Boolean,
    private val authorized: suspend () -> Boolean,
    upcoming: suspend () -> List<T>,
    schedule: suspend (List<T>) -> Boolean,
    cancel: suspend () -> Unit,
) {
    private val _uiState = MutableStateFlow(EpisodeReleaseNotificationsUiState())
    val uiState: StateFlow<EpisodeReleaseNotificationsUiState> = _uiState.asStateFlow()

    @Volatile
    private var hasLoaded = false
    private val scheduler = EpisodeNotificationScheduler(
        enabled = { _uiState.value.isEnabled },
        authorized = authorized,
        upcoming = upcoming,
        schedule = schedule,
        cancel = cancel,
    )

    init {
        scope.launch {
            _uiState.map { it.isEnabled }.distinctUntilChanged().collectLatest { enabled ->
                if (!enabled) return@collectLatest
                coroutineScope {
                    launch { watchCalendar() }
                    completedRefreshes().collect { refreshScheduledNotifications() }
                }
            }
        }
    }

    fun ensureLoaded() {
        if (hasLoaded) return
        loadSettings()
        scope.launch {
            syncAuthorizationState(refreshIfEnabled = true)
        }
    }

    fun onProfileChanged() {
        loadSettings()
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

    fun applyFromSyncEnabled(enabled: Boolean) {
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

            val granted = request()

            if (!granted) {
                _uiState.value = _uiState.value.copy(
                    isEnabled = false,
                    isLoading = false,
                    permissionGranted = false,
                    errorMessage = permissionDenied(),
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

    private fun loadSettings() {
        hasLoaded = true
        scheduler.invalidate()

        _uiState.value = EpisodeReleaseNotificationsUiState(
            isEnabled = load(),
            permissionGranted = false,
            errorMessage = null,
        )
    }

    private fun persist() = save(_uiState.value.isEnabled)

    private suspend fun syncAuthorizationState(refreshIfEnabled: Boolean) {
        val granted = authorized()

        _uiState.value = _uiState.value.copy(
            permissionGranted = granted,
            errorMessage = when {
                _uiState.value.isEnabled && !granted -> permissionDenied()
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
                permissionDenied()
            } else null,
        )
    }

    private suspend fun clearScheduledNotifications() = scheduler.clear()
}
