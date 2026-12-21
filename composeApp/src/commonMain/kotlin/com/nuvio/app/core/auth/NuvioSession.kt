package com.nuvio.app.core.auth

import com.nuvio.app.core.build.AppVersionConfig
import com.nuvio.app.core.network.NuvioApi
import com.nuvio.app.core.network.NuvioApiException
import com.nuvio.app.core.network.ServerConfiguration
import com.nuvio.app.core.network.ServerConfigurationRepository
import com.nuvio.app.core.sync.SyncClientIdentity
import io.ktor.util.date.GMTDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Native sessions are independent of the Supabase SDK and bound to one discovered backend. */
internal object NuvioSession {
    private val json = Json { ignoreUnknownKeys = true }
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
        val session = runCatching {
            val payload = AuthStorage.loadNuvioSession(server.backendUrl) ?: return@withLock null
            json.decodeFromString<SavedSession>(payload)
        }.getOrNull()?.takeIf { it.backendUrl == server.backendUrl && it.refreshToken.isNotBlank() }
            ?: return@withLock null
        saved = session
        try {
            refresh(server, session)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Explicit rejection clears the session. Keep the cached identity while offline.
        }
        saved?.user?.authState()
    }

    suspend fun authenticate(
        server: ServerConfiguration,
        endpoint: String,
        body: JsonObject,
    ): AuthState.Authenticated = mutex.withLock {
        checkServer(server)
        val payload = request(server, endpoint, body)
        install(server, payload).user.authState()
    }

    suspend fun accessToken(server: ServerConfiguration, rejectedToken: String? = null): String = mutex.withLock {
        checkServer(server)
        val session = saved?.takeIf { it.backendUrl == server.backendUrl }
            ?: error("No session for the selected Nuvio server")
        // A retry can reuse a concurrent refresh, but must never replay under a different account.
        check(rejectedToken == null || rejectedToken == access || rejectedToken == rotatedFrom) {
            "Nuvio session changed during the request"
        }
        access?.takeIf { it != rejectedToken && GMTDate().timestamp < expiresAt }?.let { return@withLock it }
        refresh(server, session).accessToken
    }

    suspend fun clear(server: ServerConfiguration, revoke: Boolean = false) = mutex.withLock {
        checkServer(server)
        val previous = saved?.takeIf { it.backendUrl == server.backendUrl }
        forget(server)
        if (revoke && previous != null) request(server, "logout", previous.tokenBody())
    }

    // A screen can close while the server is consuming the single-use token. Finish
    // the bounded HTTP exchange and save its replacement before releasing the lock.
    private suspend fun refresh(server: ServerConfiguration, session: SavedSession): Tokens = withContext(NonCancellable) {
        val payload = try {
            request(server, "refresh", session.tokenBody())
        } catch (e: NuvioApiException) {
            if (e.status == 401 || e.status == 403) {
                forget(server)
                AuthRepository.onNuvioSessionExpired(server)
            }
            throw e
        }
        install(server, payload, session.user.id)
    }

    private fun install(server: ServerConfiguration, payload: String, expectedUser: String? = null): Tokens {
        checkServer(server)
        val tokens = runCatching { json.decodeFromString<Tokens>(payload) }
            .getOrElse { error("Invalid Nuvio session response") }
        require(tokens.accessToken.isNotBlank() && tokens.refreshToken.isNotBlank() && tokens.expiresIn > 0)
        require(tokens.user.id.isNotBlank() && (expectedUser == null || tokens.user.id == expectedUser))
        val session = SavedSession(server.backendUrl, tokens.refreshToken, tokens.user)
        AuthStorage.saveNuvioSession(server.backendUrl, json.encodeToString(SavedSession.serializer(), session))
        saved = session
        rotatedFrom = if (expectedUser != null) access else null
        access = tokens.accessToken
        val earlyRefresh = minOf(30L, tokens.expiresIn / 10)
        expiresAt = GMTDate().timestamp + (tokens.expiresIn - earlyRefresh) * 1_000L
        return tokens
    }

    private fun forget(server: ServerConfiguration) {
        access = null
        rotatedFrom = null
        saved = null
        AuthStorage.saveNuvioSession(server.backendUrl, null)
    }

    private fun checkServer(server: ServerConfiguration) {
        check(server.isNuvioApi && server == ServerConfigurationRepository.active.value) {
            "Nuvio server changed during authentication"
        }
    }

    private suspend fun request(server: ServerConfiguration, endpoint: String, body: JsonObject) =
        NuvioApi.request("POST", "/v1/auth/$endpoint", body, authenticated = false, server = server)

    @Serializable
    private class SavedSession(val backendUrl: String, val refreshToken: String, val user: User) {
        fun tokenBody() = buildJsonObject { put("refresh_token", refreshToken) }
    }

    @Serializable
    private class Tokens(
        @SerialName("access_token") val accessToken: String,
        @SerialName("refresh_token") val refreshToken: String,
        @SerialName("expires_in") val expiresIn: Long,
        val user: User,
    )

    @Serializable
    private class User(val id: String, val email: String) {
        fun authState() = AuthState.Authenticated(id, email, isAnonymous = false)
    }
}

internal fun nuvioDeviceMetadata(): JsonObject {
    val metadata = currentDeviceClientMetadata()
    return buildJsonObject {
        put("installation_id", SyncClientIdentity.currentClientId())
        put("client_name", metadata.clientName)
        put("client_version", AppVersionConfig.VERSION_NAME)
        put("platform", metadata.platform)
        put("device_name", metadata.deviceName)
    }
}
