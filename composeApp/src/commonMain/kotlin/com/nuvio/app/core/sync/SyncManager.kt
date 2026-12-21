package com.nuvio.app.core.sync

import co.touchlab.kermit.Logger
import com.nuvio.app.core.auth.AuthRepository
import com.nuvio.app.core.auth.AuthState
import com.nuvio.app.core.build.AppFeaturePolicy
import com.nuvio.app.core.time.EpisodeReleaseDatePlatform
import com.nuvio.app.features.addons.AddonRepository
import com.nuvio.app.features.collection.CollectionSyncService
import com.nuvio.app.features.home.HomeCatalogSettingsSyncService
import com.nuvio.app.features.library.LibraryRepository
import com.nuvio.app.features.plugins.PluginRepository
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.tracking.TrackingProviderRegistry
import com.nuvio.app.features.tracking.TrackingSettingsRepository
import com.nuvio.app.features.watchprogress.WatchProgressSourceCoordinator
import kotlinx.coroutines.Dispatchers

object SyncManager {
    private val log = Logger.withTag("SyncManager")
    private val profileSyncOperations = ProfileSyncOperations(
        pullAddons = { profileId -> AddonRepository.pullFromServer(profileId) },
        pullPlugins = { profileId -> PluginRepository.pullFromServer(profileId) },
        pullProfileSettings = { profileId -> ProfileSettingsSync.pull(profileId) },
        syncProviderCredentials = { profileId -> ProviderCredentialSync.syncFromRemote(profileId) },
        pullLibrary = { profileId -> LibraryRepository.pullFromServer(profileId) },
        refreshActiveWatchSource = { profileId ->
            val result = WatchProgressSourceCoordinator.refreshActiveSource(profileId = profileId, force = true)
            check(result.succeeded) {
                "Active watch source refresh was incomplete: " +
                    "progress=${result.progressRefreshed} watched=${result.watchedHistoryRefreshed}"
            }
        },
        pullCollections = { profileId -> CollectionSyncService.pullFromServer(profileId) },
        pullHomeCatalogSettings = { profileId -> HomeCatalogSettingsSyncService.pullFromServer(profileId) },
        syncMediaServers = { profileId -> MediaServerSync.syncFromRemote(profileId) },
    )
    private val profileActivitySyncOperations = ProfileActivitySyncOperations(
        pullLibrary = { profileId -> LibraryRepository.pullFromServer(profileId) },
        pullWatchActivity = { profileId ->
            val result = WatchProgressSourceCoordinator.refreshActiveSource(profileId = profileId, force = false)
            check(result.succeeded) {
                "Active watch source refresh was incomplete: " +
                    "progress=${result.progressRefreshed} watched=${result.watchedHistoryRefreshed}"
            }
        },
    )

    private val scheduler = ScheduleProfileSync(
        profileSyncOperations = profileSyncOperations,
        profileActivitySyncOperations = profileActivitySyncOperations,
        authenticated = {
            val state = AuthRepository.state.value
            state is AuthState.Authenticated && !state.isAnonymous
        },
        activeProfileId = { ProfileRepository.activeProfileId },
        sources = {
            TrackingProviderRegistry.ensureLoaded()
            TrackingSettingsRepository.ensureLoaded()
            val settings = TrackingSettingsRepository.uiState.value
            ProfileSyncSources(settings.librarySourceMode, settings.watchProgressSource)
        },
        isProviderAuthenticated = { TrackingProviderRegistry.isAuthenticated(it) },
        pluginsEnabled = { AppFeaturePolicy.pluginsEnabled },
        pauseTransitions = { WatchProgressSourceCoordinator.pauseAutomaticTransitions() },
        resumeTransitions = { WatchProgressSourceCoordinator.resumeAutomaticTransitions() },
        nowEpochMs = EpisodeReleaseDatePlatform::nowEpochMs,
        dispatcher = Dispatchers.Default,
        accountScopeLock = LocalTransitionLock(),
        pullStateLock = LocalTransitionLock(),
        onFailure = { profileId, step, error -> log.e(error) { "Sync step failed profile=$profileId step=$step" } },
        trace = { message -> log.i { message } },
    )

    fun pullAllForProfile(profileId: Int) = scheduler.pullAllForProfile(profileId)
    internal fun cancelAccountSync() = scheduler.cancelAccountSync()
    fun requestForegroundPull(profileId: Int, force: Boolean = false) = scheduler.requestForegroundPull(profileId, force)
    fun startPeriodicNuvioSyncPull(profileId: Int) = scheduler.startPeriodicNuvioSyncPull(profileId)
    fun stopPeriodicNuvioSyncPull() = scheduler.stopPeriodicNuvioSyncPull()
}
