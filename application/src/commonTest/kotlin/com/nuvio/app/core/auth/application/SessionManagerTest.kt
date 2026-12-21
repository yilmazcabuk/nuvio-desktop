package com.nuvio.app.core.auth.application

import com.nuvio.app.core.auth.AuthState
import com.nuvio.app.core.network.ServerCapabilities
import com.nuvio.app.core.network.ServerConfiguration
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class SessionManagerTest {
    private class Rejected(val status: Int) : Exception("refresh rejected")

    private val server = ServerConfiguration(
        "https://self.example", "", ServerCapabilities(true, true), true,
        discoveryVersion = 2, apiVersion = "v1",
    )
    private val user = AuthState.Authenticated("abc", "user@example.test", false)
    private val credentials = Credentials.Email("user@example.test", "password")
    private val initial = SessionGrant("first", "one", 60, user)
    private var saved: SavedSession? = null
    private var now = 0L
    private var expired = false

    private fun manager(refresh: suspend (String) -> SessionGrant): SessionManager = SessionManager(
        gateway = object : SessionGateway {
            override suspend fun authenticate(server: ServerConfiguration, credentials: Credentials) = initial
            override suspend fun refresh(server: ServerConfiguration, refreshToken: String) = refresh(refreshToken)
            override suspend fun logout(server: ServerConfiguration, refreshToken: String) = Unit
        },
        store = object : SessionStore {
            override fun load(backendUrl: String) = saved
            override fun save(backendUrl: String, session: SavedSession?) { saved = session }
        },
        activeServer = { server },
        nowMillis = { now },
        onExpired = { expired = true },
    )

    @Test
    fun rotatesEarlyAndReusesTheReplacementForAConcurrentRejection() = runTest {
        var calls = 0
        val manager = manager { token ->
            assertEquals("one", token)
            calls++
            SessionGrant("second", "two", 60, user)
        }
        manager.authenticate(server, credentials)
        now = 53_999
        assertEquals("first", manager.accessToken(server))
        now++
        assertEquals("second", manager.accessToken(server))
        assertEquals("second", manager.accessToken(server, rejectedToken = "first"))
        assertEquals(1, calls)
        assertEquals("two", saved?.refreshToken)
    }

    @Test
    fun cancellationAfterConsumptionStillPersistsTheRotatedToken() = runTest {
        val consumed = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val manager = manager {
            consumed.complete(Unit)
            release.await()
            SessionGrant("second", "two", 60, user)
        }
        manager.authenticate(server, credentials)
        val request = launch { manager.accessToken(server, rejectedToken = "first") }
        consumed.await()
        request.cancel()
        release.complete(Unit)
        request.join()
        assertEquals("two", saved?.refreshToken)
        assertEquals("second", manager.accessToken(server))
    }

    @Test
    fun aRejectedRefreshClearsStorageAndNotifiesTheAccountOwner() = runTest {
        val manager = manager { throw RefreshRejected(Rejected(403)) }
        manager.authenticate(server, credentials)
        val thrown = assertFailsWith<Rejected> { manager.accessToken(server, "first") }
        assertEquals(403, thrown.status)
        assertNull(saved)
        assertEquals(true, expired)
        assertFailsWith<IllegalStateException> { manager.accessToken(server) }
    }

    @Test
    fun rejectsARefreshForAnotherAccountBeforeSavingIt() = runTest {
        val manager = manager { SessionGrant("other", "two", 60, user.copy(userId = "other")) }
        manager.authenticate(server, credentials)
        assertFailsWith<IllegalArgumentException> { manager.accessToken(server, rejectedToken = "first") }
        assertEquals(user, saved?.user)
        assertEquals("one", saved?.refreshToken)
    }
}
