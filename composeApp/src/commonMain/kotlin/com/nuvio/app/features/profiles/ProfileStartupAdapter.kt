package com.nuvio.app

import com.nuvio.app.core.sync.ProfileSettingsSync
import com.nuvio.app.core.sync.SyncManager
import com.nuvio.app.features.addons.AddonRepository
import com.nuvio.app.features.addons.enabledAddons
import com.nuvio.app.features.collection.CollectionRepository
import com.nuvio.app.features.collection.CollectionSyncService
import com.nuvio.app.features.downloads.DownloadsRepository
import com.nuvio.app.features.home.HomeCatalogSettingsRepository
import com.nuvio.app.features.library.LibraryRepository
import com.nuvio.app.features.notifications.EpisodeReleaseNotificationsRepository
import com.nuvio.app.features.p2p.P2pSettingsRepository
import com.nuvio.app.features.player.PlayerSettingsRepository
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.profiles.application.OpenProfiles
import com.nuvio.app.features.trakt.TraktAuthRepository
import com.nuvio.app.features.trakt.TraktSettingsRepository
import com.nuvio.app.features.watched.WatchedRepository
import com.nuvio.app.features.watchprogress.ContinueWatchingEnrichmentCache
import com.nuvio.app.features.watchprogress.ContinueWatchingPreferencesRepository
import com.nuvio.app.features.watchprogress.WatchProgressRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun openProfiles(scope: CoroutineScope) = OpenProfiles(
    scope = scope,
    loadAccount = ProfileRepository::ensureLoaded,
    clearAccount = ProfileRepository::clearInMemory,
    pullProfiles = { ProfileRepository.pullProfiles() },
    switch = ProfileRepository::switchToProfile,
    warm = ::warmProfileBoundRepositories,
    sync = { index -> withContext(Dispatchers.Default) { SyncManager.pullAllForProfile(index) } },
)

private suspend fun warmProfileBoundRepositories() {
    withContext(Dispatchers.Default) {
        AddonRepository.initialize()
        CollectionRepository.initialize()
        val enabledAddons = AddonRepository.uiState.value.addons.enabledAddons()
        ContinueWatchingPreferencesRepository.ensureLoaded()
        DownloadsRepository.ensureLoaded()
        EpisodeReleaseNotificationsRepository.ensureLoaded()
        HomeCatalogSettingsRepository.syncCatalogs(enabledAddons)
        LibraryRepository.ensureLoaded()
        P2pSettingsRepository.ensureLoaded()
        PlayerSettingsRepository.ensureLoaded()
        TraktAuthRepository.ensureLoaded()
        TraktSettingsRepository.ensureLoaded()
        WatchedRepository.ensureLoaded()
        WatchProgressRepository.ensureLoaded()
        ContinueWatchingEnrichmentCache.warm(
            profileId = ProfileRepository.activeProfileId,
            source = WatchProgressRepository.uiState.value.source,
        )
        CollectionSyncService.startObserving()
        ProfileSettingsSync.startObserving()
    }
}
