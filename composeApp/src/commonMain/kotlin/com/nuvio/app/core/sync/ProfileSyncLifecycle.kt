package com.nuvio.app.core.sync

import com.nuvio.app.core.auth.DeviceSessionRegistration
import com.nuvio.app.core.network.NetworkStatusRepository
import com.nuvio.app.features.membership.MemberAccessRepository
import com.nuvio.app.features.usenet.UsenetRepository
import com.nuvio.app.features.watchprogress.WatchProgressSourceCoordinator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun profileSyncLifecycle() = MaintainProfileSync(
    profiles = object : ProfileSyncPort {
        override suspend fun pullProfile(profileId: Int) = withContext(Dispatchers.Default) {
            SyncManager.pullAllForProfile(profileId)
        }

        override fun pullInForeground(profileId: Int) = SyncManager.requestForegroundPull(profileId)
        override fun startPeriodicPull(profileId: Int) = SyncManager.startPeriodicNuvioSyncPull(profileId)
        override fun stopPeriodicPull() = SyncManager.stopPeriodicNuvioSyncPull()

        override suspend fun refreshWatchSource(profileId: Int): Boolean =
            WatchProgressSourceCoordinator.refreshActiveSource(profileId = profileId, force = true).succeeded
    },
    visibility = AppForegroundMonitor::events,
    onForeground = {
        UsenetRepository.onAppForegrounded()
        NetworkStatusRepository.requestForegroundRefresh()
        DeviceSessionRegistration.registerIfAuthenticated()
        MemberAccessRepository.refreshIfStale()
    },
    onBackground = UsenetRepository::onAppBackgrounded,
)
