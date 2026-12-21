package com.nuvio.app.core.auth.application

import com.nuvio.app.core.auth.AuthState
import com.nuvio.app.core.auth.SessionIssue
import com.nuvio.app.core.network.ServerCapabilities
import com.nuvio.app.core.network.ServerConfiguration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ManageAccountTest {
    private class Account : LegacyAccountService, AccountPreferences, SessionStore, SessionGateway {
        val events = mutableListOf<String>()
        var accountId: String? = null
        var signOutFailure: Throwable? = null
        override var hadAccountSession = true
        override var signedOutNotice = false
        override fun anonymousId() = accountId
        override fun saveAnonymousId(userId: String) { accountId = userId }
        override fun clearAnonymousId() { accountId = null }
        override fun sessions() = flowOf(AuthState.Unauthenticated)
        override suspend fun authenticate(credentials: Credentials.Email) = Unit
        override suspend fun validate() = Unit
        override suspend fun refresh() = Unit
        override suspend fun signOut() {
            events += "remote"
            signOutFailure?.let { throw it }
        }
        override suspend fun clearSession() { events += "clear" }
        override suspend fun deleteAccount() = Unit
        override fun issue(error: Throwable) = SessionIssue(null, error.message.orEmpty())
        override fun load(backendUrl: String) = null
        override fun save(backendUrl: String, session: SavedSession?) = Unit
        override suspend fun authenticate(server: ServerConfiguration, credentials: Credentials): SessionGrant =
            error("unexpected native authentication")
        override suspend fun refresh(server: ServerConfiguration, refreshToken: String): SessionGrant =
            error("unexpected native refresh")
        override suspend fun logout(server: ServerConfiguration, refreshToken: String) = Unit
    }

    private fun CoroutineScope.manage(account: Account): ManageAccount {
        val server = ServerConfiguration("url", "key", ServerCapabilities(true, true), false)
        return ManageAccount(
            scope = this,
            currentServer = { server },
            preferences = account,
            legacy = account,
            nuvioSession = SessionManager(account, account, { server }, { 0 }, {}),
            newAnonymousId = { "guest" },
            deleteNativeAccount = {},
            wipeLocalAccount = { account.events += "wipe" },
            cancelDeviceLink = { account.events += "cancel" },
            text = { it.name },
            userFacingError = { null },
            report = { _, _ -> },
        )
    }

    @Test
    fun cancellationIsRethrownOnlyAfterLocalCleanup() = runTest {
        val account = Account().apply { signOutFailure = CancellationException() }
        val manage = manage(account)
        assertFailsWith<CancellationException> { manage.signOut() }
        assertEquals(listOf("remote", "clear", "wipe"), account.events)
        assertEquals(AuthState.Unauthenticated, manage.state.value)
    }

    @Test
    fun guestSignOutDoesNotRevokeRemoteSessions() = runTest {
        val account = Account()
        val manage = manage(account)
        manage.signInAnonymously()
        assertEquals(AuthState.Authenticated("guest", null, true), manage.state.value)
        assertTrue(manage.signOut().isSuccess)
        assertEquals(listOf("wipe"), account.events)
        assertEquals(null, account.accountId)
    }

    @Test
    fun serverSwitchStopsLinkingWithoutWipingAccountData() = runTest {
        val account = Account()
        val manage = manage(account)
        assertTrue(manage.prepareForServerSwitch().isSuccess)
        assertEquals(listOf("cancel", "clear"), account.events)
    }
}
