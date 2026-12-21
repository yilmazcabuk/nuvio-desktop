package com.nuvio.app.core.sync

import com.nuvio.app.features.library.LibrarySourceMode
import com.nuvio.app.features.tracking.TrackingProviderId
import com.nuvio.app.features.tracking.WatchProgressSource
import com.nuvio.app.features.tracking.effectiveLibrarySourceMode
import com.nuvio.app.features.tracking.effectiveWatchProgressSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val FOREGROUND_PULL_DELAY_MS = 2500L
private const val FOREGROUND_ACTIVITY_PULL_MIN_INTERVAL_MS = 2 * 60_000L
private const val FULL_PULL_MIN_INTERVAL_MS = 10_000L
private const val PERIODIC_NUVIO_SYNC_PULL_INTERVAL_MS = 15 * 60_000L

data class ProfileSyncSources(
    val library: LibrarySourceMode,
    val progress: WatchProgressSource,
)

class ScheduleProfileSync(
    private val profileSyncOperations: ProfileSyncOperations,
    private val profileActivitySyncOperations: ProfileActivitySyncOperations,
    private val authenticated: () -> Boolean,
    private val activeProfileId: () -> Int,
    private val sources: () -> ProfileSyncSources,
    private val isProviderAuthenticated: (TrackingProviderId) -> Boolean,
    private val pluginsEnabled: () -> Boolean,
    private val pauseTransitions: () -> Unit,
    private val resumeTransitions: () -> Unit,
    private val nowEpochMs: () -> Long,
    private val dispatcher: CoroutineDispatcher,
    private val accountScopeLock: TransitionLock,
    private val pullStateLock: TransitionLock,
    private val onFailure: (Int, ProfileSyncStep, Throwable) -> Unit,
    private val trace: (String) -> Unit = {},
) {
    private val syncRequestGate = ProfileSyncRequestGate()
    private var accountScopeJob: Job = SupervisorJob()
    private var accountScope = CoroutineScope(accountScopeJob + dispatcher)
    private var foregroundPullJob: Job? = null
    private var foregroundPullProfileId: Int? = null
    private var periodicNuvioSyncPullJob: Job? = null
    private var periodicNuvioSyncProfileId: Int? = null
    private var activityPullFreshness = ProfilePullFreshness()
    private var fullPullFreshness = ProfilePullFreshness()

    fun pullAllForProfile(profileId: Int) {
        startFullProfilePull(profileId = profileId, reason = "requested")
    }

    fun cancelAccountSync() {
        syncRequestGate.cancel()
        val previousAccountJob = accountScopeLock.locked {
            accountScopeJob.also {
                accountScopeJob = SupervisorJob()
                accountScope = CoroutineScope(accountScopeJob + dispatcher)
            }
        }
        previousAccountJob.cancel()
        val foregroundJob = pullStateLock.locked {
            foregroundPullJob.also {
                foregroundPullJob = null
                foregroundPullProfileId = null
                activityPullFreshness = ProfilePullFreshness()
                fullPullFreshness = ProfilePullFreshness()
            }
        }
        foregroundJob?.cancel()
        stopPeriodicNuvioSyncPull()
    }

    private fun accountScopeSnapshot(): CoroutineScope = accountScopeLock.locked {
        accountScope
    }

    fun requestForegroundPull(profileId: Int, force: Boolean = false) {
        if (!authenticated()) return

        if (!force && hasRecentActivityPull(profileId)) {
            return
        }
        lateinit var requestJob: Job
        val (previousJob, nextJob) = pullStateLock.locked {
            if (
                !force &&
                foregroundPullJob?.isCompleted == false &&
                foregroundPullProfileId == profileId
            ) {
                return@locked null
            }

            val oldJob = foregroundPullJob
            requestJob = accountScopeSnapshot().launch(start = CoroutineStart.LAZY) {
                try {
                    if (!force) {
                        delay(FOREGROUND_PULL_DELAY_MS)
                    }
                    if (!force && hasRecentActivityPull(profileId)) return@launch
                    if (activeProfileId() != profileId) return@launch
                    startActivityProfilePull(profileId = profileId, reason = "foreground")
                } finally {
                    pullStateLock.locked {
                        if (foregroundPullJob === requestJob) {
                            foregroundPullJob = null
                            foregroundPullProfileId = null
                        }
                    }
                }
            }
            foregroundPullProfileId = profileId
            foregroundPullJob = requestJob
            oldJob to requestJob
        } ?: return
        previousJob?.cancel()
        nextJob.start()
    }

    private fun hasRecentActivityPull(profileId: Int): Boolean =
        pullStateLock.locked {
            activityPullFreshness.isRecent(
                profileId = profileId,
                nowEpochMs = nowEpochMs(),
                minIntervalMs = FOREGROUND_ACTIVITY_PULL_MIN_INTERVAL_MS,
            )
        }

    private fun startFullProfilePull(
        profileId: Int,
        reason: String,
    ) {
        if (!authenticated()) return
        if (activeProfileId() != profileId) return
        if (hasRecentFullPull(profileId)) return

        val result = syncRequestGate.launch(
            scope = accountScopeSnapshot(),
            profileId = profileId,
            kind = ProfileSyncRequestKind.Full,
        ) {
            if (!authenticated()) return@launch
            if (activeProfileId() != profileId) return@launch

            trace("Full profile sync started profile=$profileId reason=$reason")
            pauseTransitions()
            val syncResult = try {
                runOrderedProfileSync(
                    profileId = profileId,
                    pluginsEnabled = pluginsEnabled(),
                    operations = profileSyncOperations,
                    onFailure = { step, error ->
                        onFailure(profileId, step, error)
                    },
                )
            } finally {
                resumeTransitions()
            }
            pullStateLock.locked {
                activityPullFreshness = activityPullFreshness.recordIfSuccessful(
                    profileId = profileId,
                    completedAtEpochMs = nowEpochMs(),
                    result = syncResult,
                )
                fullPullFreshness = fullPullFreshness.recordIfSuccessful(
                    profileId = profileId,
                    completedAtEpochMs = nowEpochMs(),
                    result = syncResult,
                )
            }
            if (!syncResult.succeeded) {
                trace(
                    "Full profile sync incomplete profile=$profileId reason=$reason " +
                        "failedSteps=${syncResult.failedSteps}"
                )
            }
            trace("Full profile sync completed profile=$profileId reason=$reason")
        }

        when (result) {
            ProfileSyncRequestResult.Started -> Unit
            ProfileSyncRequestResult.Coalesced -> {
                trace("Full profile sync coalesced profile=$profileId reason=$reason")
            }
            ProfileSyncRequestResult.Replaced -> {
                trace("Full profile sync replaced stale profile request with profile=$profileId reason=$reason")
            }
        }
    }

    private fun hasRecentFullPull(profileId: Int): Boolean =
        pullStateLock.locked {
            fullPullFreshness.isRecent(
                profileId = profileId,
                nowEpochMs = nowEpochMs(),
                minIntervalMs = FULL_PULL_MIN_INTERVAL_MS,
            )
        }

    private fun startActivityProfilePull(
        profileId: Int,
        reason: String,
        pullLibrary: Boolean = true,
        pullWatchActivity: Boolean = true,
    ) {
        if (!authenticated()) return
        if (activeProfileId() != profileId) return

        val result = syncRequestGate.launch(
            scope = accountScopeSnapshot(),
            profileId = profileId,
            kind = ProfileSyncRequestKind.Activity,
        ) {
            if (!authenticated()) return@launch
            if (activeProfileId() != profileId) return@launch

            trace("Activity sync started profile=$profileId reason=$reason")
            val syncResult = runActivityProfileSync(
                profileId = profileId,
                pullLibrary = pullLibrary,
                pullWatchActivity = pullWatchActivity,
                operations = profileActivitySyncOperations,
                onFailure = { step, error ->
                    onFailure(profileId, step, error)
                },
            )
            pullStateLock.locked {
                activityPullFreshness = activityPullFreshness.recordIfSuccessful(
                    profileId = profileId,
                    completedAtEpochMs = nowEpochMs(),
                    result = syncResult,
                )
            }
            if (!syncResult.succeeded) {
                trace(
                    "Activity sync incomplete profile=$profileId reason=$reason failedSteps=${syncResult.failedSteps}"
                )
            }
            trace("Activity sync completed profile=$profileId reason=$reason")
        }

        if (result == ProfileSyncRequestResult.Coalesced) {
            trace("Activity sync coalesced profile=$profileId reason=$reason")
        }
    }

    fun startPeriodicNuvioSyncPull(profileId: Int) {
        if (!authenticated()) {
            stopPeriodicNuvioSyncPull()
            return
        }
        if (periodicNuvioSyncPullJob?.isActive == true && periodicNuvioSyncProfileId == profileId) return

        stopPeriodicNuvioSyncPull()
        periodicNuvioSyncProfileId = profileId
        periodicNuvioSyncPullJob = accountScopeSnapshot().launch {
            while (isActive) {
                delay(PERIODIC_NUVIO_SYNC_PULL_INTERVAL_MS)

                if (!authenticated()) {
                    continue
                }
                if (activeProfileId() != profileId) {
                    continue
                }

                val settings = sources()
                val shouldPullLibrary = effectiveLibrarySourceMode(
                    requestedSource = settings.library,
                    isProviderAuthenticated = isProviderAuthenticated,
                ) == LibrarySourceMode.LOCAL
                val shouldPullWatchProgress = effectiveWatchProgressSource(
                    requestedSource = settings.progress,
                    isProviderAuthenticated = isProviderAuthenticated,
                ) == WatchProgressSource.NUVIO_SYNC

                if (!shouldPullLibrary && !shouldPullWatchProgress) {
                    continue
                }

                startActivityProfilePull(
                    profileId = profileId,
                    reason = "periodic",
                    pullLibrary = shouldPullLibrary,
                    pullWatchActivity = shouldPullWatchProgress,
                )
            }
        }
    }

    fun stopPeriodicNuvioSyncPull() {
        periodicNuvioSyncPullJob?.cancel()
        periodicNuvioSyncPullJob = null
        periodicNuvioSyncProfileId = null
    }
}
