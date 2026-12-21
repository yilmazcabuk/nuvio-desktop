package com.nuvio.app.core.auth.application

import com.nuvio.app.core.auth.AuthState
import com.nuvio.app.core.network.ServerConfiguration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

// Avoid generated toString implementations for credentials and tokens.
sealed interface Credentials {
    class Email(val email: String, val password: String, val register: Boolean = false) : Credentials
    class Device(val code: String, val nonce: String) : Credentials
}

class SessionGrant(
    val accessToken: String,
    val refreshToken: String,
    val expiresInSeconds: Long,
    val user: AuthState.Authenticated,
)

class SavedSession(
    val backendUrl: String,
    val refreshToken: String,
    val user: AuthState.Authenticated,
)

interface SessionStore {
    fun load(backendUrl: String): SavedSession?
    fun save(backendUrl: String, session: SavedSession?)
}

/** A definitive rejection must clear the session. A transport failure must leave it available offline. */
class RefreshRejected(val failure: Exception) : Exception(failure)

interface SessionGateway {
    suspend fun authenticate(server: ServerConfiguration, credentials: Credentials): SessionGrant
    /** Throws [RefreshRejected] only when the server explicitly rejects the refresh token. */
    suspend fun refresh(server: ServerConfiguration, refreshToken: String): SessionGrant
    suspend fun logout(server: ServerConfiguration, refreshToken: String)
}

class SessionManager(
    private val gateway: SessionGateway,
    private val store: SessionStore,
    private val activeServer: () -> ServerConfiguration,
    private val nowMillis: () -> Long,
    private val onExpired: suspend (ServerConfiguration) -> Unit,
) {
    // A refresh token can be used exactly once. Serialize every rotation and its durable write.
    private val mutex = Mutex()
    private var saved: SavedSession? = null
    private var access: String? = null
    private var rotatedFrom: String? = null
    private var expiresAt = 0L

    suspend fun restore(server: ServerConfiguration): AuthState.Authenticated? = mutex.withLock {
        checkServer(server)
        saved = null
        access = null
        rotatedFrom = null
        val session = store.load(server.backendUrl)
            ?.takeIf { it.backendUrl == server.backendUrl && it.refreshToken.isNotBlank() }
            ?: return@withLock null
        saved = session
        try {
            refresh(server, session)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Explicit rejection clears the session. Keep the cached identity while offline.
        }
        saved?.user
    }

    suspend fun authenticate(
        server: ServerConfiguration,
        credentials: Credentials,
    ): AuthState.Authenticated = mutex.withLock {
        checkServer(server)
        install(server, gateway.authenticate(server, credentials)).user
    }

    suspend fun accessToken(server: ServerConfiguration, rejectedToken: String? = null): String = mutex.withLock {
        checkServer(server)
        val session = saved?.takeIf { it.backendUrl == server.backendUrl }
            ?: error("No session for the selected Nuvio server")
        // A retry can reuse a concurrent refresh, but must never replay under a different account.
        check(rejectedToken == null || rejectedToken == access || rejectedToken == rotatedFrom) {
            "Nuvio session changed during the request"
        }
        access?.takeIf { it != rejectedToken && nowMillis() < expiresAt }?.let { return@withLock it }
        refresh(server, session).accessToken
    }

    suspend fun clear(server: ServerConfiguration, revoke: Boolean = false) = mutex.withLock {
        checkServer(server)
        val previous = saved?.takeIf { it.backendUrl == server.backendUrl }
        forget(server)
        if (revoke && previous != null) gateway.logout(server, previous.refreshToken)
    }

    // A screen can close while the server is consuming the single-use token. Finish
    // the bounded HTTP exchange and save its replacement before releasing the lock.
    private suspend fun refresh(server: ServerConfiguration, session: SavedSession): SessionGrant = withContext(NonCancellable) {
        val tokens = try {
            gateway.refresh(server, session.refreshToken)
        } catch (rejection: RefreshRejected) {
            forget(server)
            onExpired(server)
            throw rejection.failure
        }
        install(server, tokens, session.user.userId)
    }

    private fun install(server: ServerConfiguration, tokens: SessionGrant, expectedUser: String? = null): SessionGrant {
        checkServer(server)
        require(tokens.accessToken.isNotBlank() && tokens.refreshToken.isNotBlank() && tokens.expiresInSeconds > 0)
        require(tokens.user.userId.isNotBlank() && (expectedUser == null || tokens.user.userId == expectedUser))
        val session = SavedSession(server.backendUrl, tokens.refreshToken, tokens.user)
        store.save(server.backendUrl, session)
        saved = session
        rotatedFrom = if (expectedUser != null) access else null
        access = tokens.accessToken
        val earlyRefresh = minOf(30L, tokens.expiresInSeconds / 10)
        expiresAt = nowMillis() + (tokens.expiresInSeconds - earlyRefresh) * 1_000L
        return tokens
    }

    private fun forget(server: ServerConfiguration) {
        access = null
        rotatedFrom = null
        saved = null
        store.save(server.backendUrl, null)
    }

    private fun checkServer(server: ServerConfiguration) {
        check(server.isNuvioApi && server == activeServer()) {
            "Nuvio server changed during authentication"
        }
    }
}
