package com.nuvio.app.features.profiles.application

import com.nuvio.app.core.auth.AuthState
import com.nuvio.app.core.network.NetworkCondition
import com.nuvio.app.features.profiles.ProfileAccess
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class OpenProfilesTest {
    private val calls = mutableListOf<String>()

    private fun workflow(scope: CoroutineScope) = OpenProfiles(
        scope = scope,
        loadAccount = { calls += "load $it" },
        clearAccount = { calls += "clear" },
        pullProfiles = { calls += "pull" },
        switch = { calls += "switch $it" },
        warm = { calls += "warm" },
        sync = { calls += "sync $it" },
    )

    @Test
    fun networkChangesDoNotRestartEntryAndAuthenticationWaitsForTheCache() = runTest {
        val open = workflow(this)
        val ready = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        open.reconcile(AuthState.Loading, NetworkCondition.Unknown, true, false) {
            calls += "cached"
            started.complete(Unit)
            ready.await()
        }
        started.await()
        open.reconcile(AuthState.Loading, NetworkCondition.Checking, true, false) { error("duplicate") }
        val result = async {
            open.reconcile(AuthState.Authenticated("user", null, false), NetworkCondition.Online, true, false) {
                error("unexpected cached entry")
            }
        }
        testScheduler.runCurrent()
        assertFalse(result.isCompleted)
        ready.complete(Unit)
        assertEquals(ProfileAccess.Authenticated, result.await())
        assertEquals(listOf("cached", "load user"), calls)
    }

    @Test
    fun signingInCancelsOutstandingCachedEntryBeforeClearing() = runTest {
        val open = workflow(this)
        val started = CompletableDeferred<Unit>()
        open.reconcile(AuthState.Loading, NetworkCondition.Unknown, true, false) {
            try {
                started.complete(Unit)
                awaitCancellation()
            } finally {
                calls += "cancelled"
            }
        }
        started.await()
        val access = open.reconcile(AuthState.Unauthenticated, NetworkCondition.Online, false, true) {}
        assertEquals(ProfileAccess.SignIn, access)
        assertEquals(listOf("cancelled", "clear"), calls)
    }

    @Test
    fun selectingWarmsTheNewProfileBeforeOptionalSync() = runTest {
        val open = workflow(this)
        open.refresh("user")
        open.select(1, syncOnEnter = false)
        open.select(2, syncOnEnter = true)
        assertEquals(listOf("load user", "pull", "switch 1", "warm", "switch 2", "warm", "sync 2"), calls)
    }
}
