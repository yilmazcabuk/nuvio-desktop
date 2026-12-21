package com.nuvio.app.core.sync

import com.nuvio.app.core.auth.AuthState
import com.nuvio.app.core.network.NetworkCondition
import kotlinx.coroutines.flow.Flow

enum class AppVisibility { Foreground, Background }

interface ProfileSyncPort {
    suspend fun pullProfile(profileId: Int)
    fun pullInForeground(profileId: Int)
    fun startPeriodicPull(profileId: Int)
    fun stopPeriodicPull()
    suspend fun refreshWatchSource(profileId: Int): Boolean
}

class MaintainProfileSync(
    private val profiles: ProfileSyncPort,
    private val visibility: () -> Flow<AppVisibility>,
    private val onForeground: suspend () -> Unit,
    private val onBackground: () -> Unit,
) {
    private var reconnectPending = false

    suspend fun networkChanged(condition: NetworkCondition, account: AuthState, profileId: Int) {
        if (condition.isOfflineLike) reconnectPending = true
        if (!reconnectPending || condition != NetworkCondition.Online) return

        if (account is AuthState.Authenticated && !account.isAnonymous) {
            profiles.pullInForeground(profileId)
            reconnectPending = false
        } else if (profiles.refreshWatchSource(profileId)) {
            reconnectPending = false
        }
    }

    suspend fun observe(account: AuthState, activeProfile: Int?) {
        val profile = activeProfile?.takeIf { account is AuthState.Authenticated && !account.isAnonymous }
        try {
            if (profile != null) profiles.pullProfile(profile)
            visibility().collect { event ->
                when (event) {
                    AppVisibility.Foreground -> {
                        onForeground()
                        if (profile == null) {
                            profiles.stopPeriodicPull()
                        } else {
                            profiles.startPeriodicPull(profile)
                            profiles.pullInForeground(profile)
                        }
                    }
                    AppVisibility.Background -> {
                        onBackground()
                        profiles.stopPeriodicPull()
                    }
                }
            }
        } finally {
            profiles.stopPeriodicPull()
        }
    }
}
