package com.nuvio.app.features.auth

import com.nuvio.app.core.auth.AuthRepository
import com.nuvio.app.core.network.NetworkStatusRepository
import com.nuvio.app.core.network.ServerConfigurationRepository
import com.nuvio.app.core.network.ServerDiscoveryService
import com.nuvio.app.core.network.SupabaseProvider
import com.nuvio.app.core.server.application.ServerSession
import com.nuvio.app.core.server.application.SwitchServer
import com.nuvio.app.features.profiles.AvatarRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

internal val serverConnectionController by lazy {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val session = object : ServerSession {
        override suspend fun clear() = AuthRepository.prepareForServerSwitch()

        override suspend fun restart() {
            SupabaseProvider.reset()
            AuthRepository.reinitialize()
            NetworkStatusRepository.requestRefresh(force = true)
            scope.launch { AvatarRepository.refreshAvatars(force = true) }
        }
    }
    val selection = ServerConfigurationRepository.selection
    ServerConnectionController(
        scope = scope,
        activeServer = selection.active,
        discoverServer = ServerDiscoveryService::discover,
        switchServer = SwitchServer(selection, session),
    )
}
