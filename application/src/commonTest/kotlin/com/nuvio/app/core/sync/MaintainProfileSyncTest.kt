package com.nuvio.app.core.sync

import com.nuvio.app.core.auth.AuthState
import com.nuvio.app.core.network.NetworkCondition
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class MaintainProfileSyncTest {
    private val account = AuthState.Authenticated("user", null, false)
    private val events = mutableListOf<String>()
    private val port = object : ProfileSyncPort {
        override suspend fun pullProfile(profileId: Int) { events += "pull $profileId" }
        override fun pullInForeground(profileId: Int) { events += "refresh $profileId" }
        override fun startPeriodicPull(profileId: Int) { events += "start $profileId" }
        override fun stopPeriodicPull() { events += "stop" }
        override suspend fun refreshWatchSource(profileId: Int): Boolean {
            events += "watch $profileId"
            return false
        }
    }

    private fun lifecycle(visibility: Flow<AppVisibility> = flowOf(AppVisibility.Foreground, AppVisibility.Background)) =
        MaintainProfileSync(port, { visibility }, { events += "foreground" }, { events += "background" })

    @Test
    fun onlyMembersStartPeriodicPulls() = runTest {
        lifecycle().observe(account, 2)
        assertEquals(listOf("pull 2", "foreground", "start 2", "refresh 2", "background", "stop", "stop"), events)
        events.clear()
        lifecycle().observe(account.copy(isAnonymous = true), 2)
        assertEquals(listOf("foreground", "stop", "background", "stop", "stop"), events)
    }

    @Test
    fun switchingProfilesCancelsThePreviousPeriodicRefresh() = runTest {
        val ready = CompletableDeferred<Unit>()
        val lifecycle = lifecycle(flow {
            emit(AppVisibility.Foreground)
            ready.complete(Unit)
            awaitCancellation()
        })
        val job = launch { lifecycle.observe(account, 3) }
        ready.await()
        job.cancelAndJoin()
        assertEquals(listOf("pull 3", "foreground", "start 3", "refresh 3", "stop"), events)
    }

    @Test
    fun failedReconnectRemainsPendingAndUsesTheCurrentAccount() = runTest {
        val sync = lifecycle()
        sync.networkChanged(NetworkCondition.Online, account, 1)
        sync.networkChanged(NetworkCondition.NoInternet, account, 1)
        sync.networkChanged(NetworkCondition.Online, AuthState.Unauthenticated, 1)
        sync.networkChanged(NetworkCondition.Online, account, 2)
        sync.networkChanged(NetworkCondition.Online, account, 2)
        assertEquals(listOf("watch 1", "refresh 2"), events)
    }
}
