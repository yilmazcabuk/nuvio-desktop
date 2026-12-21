package com.nuvio.app.features.membership

import com.nuvio.app.core.auth.AuthState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MembershipWorkflowsTest {
    private val account = AuthState.Authenticated("first", null, false)
    private var auth: AuthState = account
    private val supporter = MemberAccess(MemberTier.SUPPORTER)
    private var now = 0L
    private val saved = mutableListOf<Pair<String, MemberAccess>>()
    private val failures = mutableListOf<Exception>()
    private fun verifier(fetch: suspend () -> MemberAccess) = VerifyMemberAccess(
        lock = object : MemberAccessLock {
            override fun <T> locked(action: () -> T): T = action()
        },
        currentAuth = { auth },
        loadCached = { if (it == account.userId) supporter else null },
        fetch = fetch,
        save = { id, access -> saved += id to access },
        warmAssets = {},
        now = { now },
        onFailure = { failures += it },
    )

    @Test
    fun startupRestoresOnlyTheSignedInAccountsCache() {
        val workflow = verifier { error("Restoring a cache must not fetch") }
        auth = AuthState.Loading
        workflow.restore()
        assertEquals(MemberAccess.None, workflow.access.value)
        auth = account.copy(userId = "second")
        workflow.restore()
        assertEquals(MemberAccess.None, workflow.access.value)
        auth = account
        workflow.restore()
        assertEquals(supporter, workflow.access.value)
        assertNull(workflow.verifiedAccess.value)
        auth = account.copy(isAnonymous = true)
        workflow.restore()
        assertEquals(MemberAccess.None, workflow.access.value)
    }

    @Test
    fun clearingDuringVerificationPreventsLateCacheWritesEvenBeforeAuthChanges() = runTest {
        val started = CompletableDeferred<Unit>()
        val response = CompletableDeferred<MemberAccess>()
        val workflow = verifier {
            started.complete(Unit)
            response.await()
        }
        val pending = launch { workflow.load() }
        started.await()
        assertEquals(supporter, workflow.access.value)
        workflow.clear { saved.clear() }
        response.complete(supporter)
        pending.join()
        assertTrue(saved.isEmpty())
        assertEquals(MemberAccess.None, workflow.access.value)
        assertNull(workflow.verifiedAccess.value)
        assertTrue(workflow.isStale(account))
    }

    @Test
    fun changingAccountsDiscardsTheResponseBeforeTheNextLoadStarts() = runTest {
        val workflow = verifier {
            auth = account.copy(userId = "second")
            supporter
        }
        workflow.load()
        assertTrue(saved.isEmpty())
        assertEquals(MemberAccess.None, workflow.access.value)
        assertNull(workflow.verifiedAccess.value)
    }

    @Test
    fun aNewerRefreshSupersedesAnOlderResponseForTheSameAccount() = runTest {
        val first = CompletableDeferred<MemberAccess>()
        val started = CompletableDeferred<Unit>()
        val workflow = verifier {
            if (started.complete(Unit)) first.await() else MemberAccess.None
        }
        val pending = launch { workflow.load() }
        started.await()
        workflow.load()
        first.complete(supporter)
        pending.join()
        assertEquals(listOf(account.userId to MemberAccess.None), saved)
        assertEquals(MemberAccess.None, workflow.access.value)
        assertEquals(MemberAccess.None, workflow.verifiedAccess.value)
    }

    @Test
    fun transientErrorsRetainCachedAccessWithoutVerifyingIt() = runTest {
        var attempts = 0
        val workflow = verifier {
            attempts++
            error("offline")
        }
        workflow.load()
        assertEquals(4, attempts)
        assertEquals(1, failures.size)
        assertEquals(supporter, workflow.access.value)
        assertNull(workflow.verifiedAccess.value)
        assertTrue(saved.isEmpty())
    }

    @Test
    fun verifiedAccessIsScopedToOneAccountAndExpiresOnSchedule() = runTest {
        val workflow = verifier { supporter }
        workflow.load()
        assertFalse(workflow.isStale(account))
        assertTrue(workflow.isStale(account.copy(userId = "second")))
        now += VerifyMemberAccess.VERIFICATION_INTERVAL_MS
        assertTrue(workflow.isStale(account))
        assertEquals(listOf("first" to supporter), saved)
        auth = account.copy(isAnonymous = true)
        workflow.load()
        assertEquals(MemberAccess.None, workflow.access.value)
        assertNull(workflow.verifiedAccess.value)
    }

    @Test
    fun cancellationDoesNotRetryOrReportFailure() = runTest {
        val workflow = verifier { throw CancellationException() }
        assertFailsWith<CancellationException> { workflow.load() }
        assertTrue(failures.isEmpty())
        assertTrue(saved.isEmpty())
    }

    @Test
    fun aFailedOverviewRefreshOnlyKeepsTheSameUsersData() = runTest {
        val overview = MembershipOverview(status = "active", tier = MemberTier.SUPPORTER)
        var offline = false
        val workflow = LoadMembershipOverview(
            fetch = { if (offline) error("offline") else overview },
            onFailure = { failures += it },
        )
        workflow.load(account)
        offline = true
        workflow.load(account)
        assertEquals(overview, workflow.state.value.overview)
        workflow.load(account.copy(userId = "second"))
        assertNull(workflow.state.value.overview)
        assertEquals("offline", workflow.state.value.errorMessage)
    }
}
