package com.nuvio.app.features.trakt

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class ManageTraktSessionTest {
    private class Client(scope: TestScope, deviceFlow: Boolean = true) : TraktSessionStore, TraktSignIn {
        val profiles = mutableMapOf<Int, TraktSession>()
        private val time = scope.testScheduler
        val grant = TraktTokenGrant("new", "new-refresh", "bearer", 3600, 0)
        var response: suspend () -> TraktRefreshResult = { TraktRefreshResult(200, grant) }
        var profile = 1
        var challenge = TraktDeviceChallenge("device", "user", interval = 2)
        val polls = mutableListOf<Long>()
        val outcomes = mutableListOf<TraktDeviceTokenResult>()
        var exchanges = 0
        var refreshes = 0
        var revoked: String? = null
        var state = TraktSession()
        var notice = TraktAuthNotice()
        val manager = ManageTraktSession(
            scope = scope,
            remote = this,
            store = this,
            activeProfile = { profile },
            nowMillis = { time.currentTime },
            useDeviceFlow = deviceFlow,
            activationUrl = "activate",
            text = { it.name },
            report = {},
            publishState = { session, update ->
                state = session
                notice = update
            },
        )

        override fun load(profileId: Int) = profiles[profileId] ?: TraktSession()
        override fun save(profileId: Int, session: TraktSession) { profiles[profileId] = session }
        override fun hasRequiredCredentials() = true
        override fun newState() = "state"
        override fun authorizationUrl(state: String) = "redirect-" + state
        override fun readRedirect(url: String) = TraktRedirect("code", url, null, null)
        override suspend fun requestDevice() = challenge
        override suspend fun pollDevice(code: String): TraktDeviceTokenResult {
            polls += time.currentTime
            return outcomes.removeAt(0)
        }
        override suspend fun exchange(code: String) = grant.also { exchanges++ }
        override suspend fun refresh(token: String): TraktRefreshResult {
            refreshes++
            return response()
        }
        override suspend fun revoke(token: String) { revoked = token }
        override suspend fun account(accessToken: String) = TraktAccountName("viewer", "slug")

        fun expired() {
            profiles[profile] = TraktSession(accessToken = "old", refreshToken = "previous", createdAt = 0, expiresIn = 30)
        }
    }

    @Test
    fun deviceSignInSlowsDownWithoutDuplicatingPollingWhenReopened() = runTest {
        val client = Client(this)
        client.outcomes += TraktDeviceTokenResult.SlowDown
        client.outcomes += TraktDeviceTokenResult.Pending
        client.outcomes += TraktDeviceTokenResult.Authorized(client.grant)
        assertNull(client.manager.onConnectRequested())
        testScheduler.runCurrent()
        assertEquals("activate", client.manager.onConnectRequested())
        testScheduler.advanceUntilIdle()
        assertEquals(listOf(2_000L, 6_000L, 10_000L), client.polls)
        assertEquals("viewer", client.state.username)
        assertTrue(client.state.isAuthenticated)
        assertNull(client.state.pendingDeviceCode)
        assertEquals(client.state, client.profiles[1])
    }

    @Test
    fun expiredDeviceCodeDoesNotSendAnotherPoll() = runTest {
        val client = Client(this)
        client.challenge = TraktDeviceChallenge("device", "user", expiresIn = 1, interval = 2)
        client.manager.onConnectRequested()
        testScheduler.advanceUntilIdle()
        assertTrue(client.polls.isEmpty())
        assertEquals(TraktAuthMessage.DEVICE_AUTHORIZATION_EXPIRED.name, client.notice.errorMessage)
        assertNull(client.profiles[1]?.pendingDeviceCode)
    }

    @Test
    fun cancellationDiscardsEvenAChallengeThatHasNotArrivedYet() = runTest {
        val client = Client(this)
        client.manager.onConnectRequested()
        client.manager.onCancelAuthorization()
        testScheduler.advanceUntilIdle()
        assertTrue(client.polls.isEmpty())
        assertFalse(client.notice.isLoading)
        assertNull(client.profiles[1]?.pendingDeviceCode)
    }

    @Test
    fun browserCallbackChecksStateBeforeExchangingAndDisconnectRevokesTheGrant() = runTest {
        val client = Client(this, deviceFlow = false)
        assertEquals("redirect-state", client.manager.onConnectRequested())
        client.manager.onAuthCallbackReceived("mismatch")
        testScheduler.advanceUntilIdle()
        assertEquals(0, client.exchanges)
        assertEquals(TraktAuthMessage.INVALID_CALLBACK_STATE.name, client.notice.errorMessage)
        client.manager.onConnectRequested()
        client.manager.onAuthCallbackReceived("state")
        testScheduler.advanceUntilIdle()
        assertEquals("new", client.manager.authorizedToken())
        client.manager.onDisconnectRequested()
        testScheduler.advanceUntilIdle()
        assertEquals("new", client.revoked)
        assertFalse(client.state.isAuthenticated)
    }

    @Test
    fun concurrentExpiredTokenRequestsShareOneRefresh() = runTest {
        val client = Client(this)
        client.expired()
        client.response = {
            delay(10)
            TraktRefreshResult(200, client.grant)
        }
        val first = async { client.manager.authorizedToken() }
        val second = async { client.manager.authorizedToken() }
        assertEquals("new", first.await())
        assertEquals("new", second.await())
        assertEquals(1, client.refreshes)
        assertEquals("new-refresh", client.profiles[1]?.refreshToken)
    }

    @Test
    fun refreshKeepsCredentialsOnTransientFailureAndCancellationButClearsRejectedCredentials() = runTest {
        val client = Client(this)
        client.expired()
        client.response = { TraktRefreshResult(503, null) }
        assertNull(client.manager.authorizedToken())
        assertTrue(client.state.isAuthenticated)
        client.response = { throw CancellationException() }
        assertFailsWith<CancellationException> { client.manager.authorizedToken() }
        assertTrue(client.state.isAuthenticated)
        client.response = { TraktRefreshResult(400, null) }
        assertNull(client.manager.authorizedToken())
        assertFalse(client.state.isAuthenticated)
        assertEquals(TraktAuthMessage.AUTHORIZATION_EXPIRED_RECONNECT.name, client.notice.errorMessage)
    }

    @Test
    fun switchingProfilesDuringRefreshCannotPublishTheOldGrant() = runTest {
        val client = Client(this)
        client.expired()
        client.response = {
            client.profile = 2
            client.manager.onProfileChanged(2)
            TraktRefreshResult(200, client.grant)
        }
        assertNull(client.manager.authorizedToken())
        assertFalse(client.state.isAuthenticated)
        assertEquals("old", client.profiles[1]?.accessToken)
        assertNull(client.profiles[2])
    }
}
