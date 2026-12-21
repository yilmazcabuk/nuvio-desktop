package com.nuvio.app.core.auth

import com.nuvio.app.core.auth.application.Credentials
import com.nuvio.app.core.auth.application.RefreshRejected
import com.nuvio.app.core.auth.application.SavedSession
import com.nuvio.app.core.auth.application.SessionGateway
import com.nuvio.app.core.auth.application.SessionGrant
import com.nuvio.app.core.auth.application.SessionManager
import com.nuvio.app.core.auth.application.SessionStore
import com.nuvio.app.core.build.AppVersionConfig
import com.nuvio.app.core.network.NuvioApi
import com.nuvio.app.core.network.NuvioApiException
import com.nuvio.app.core.network.ServerConfiguration
import com.nuvio.app.core.network.ServerConfigurationRepository
import com.nuvio.app.core.sync.SyncClientIdentity
import io.ktor.util.date.GMTDate
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal val nuvioSession = SessionManager(
    gateway = NuvioSessionGateway,
    store = PlatformSessionStore,
    activeServer = { ServerConfigurationRepository.active.value },
    nowMillis = { GMTDate().timestamp },
    onExpired = { AuthRepository.onNuvioSessionExpired(it) },
)

private val sessionJson = Json { ignoreUnknownKeys = true }

@Serializable
private class SessionUser(val id: String, val email: String) {
    fun authState() = AuthState.Authenticated(id, email, isAnonymous = false)
}

private object PlatformSessionStore : SessionStore {
    // Preserve the installed application's session schema across upgrades.
    @Serializable
    private class Stored(val backendUrl: String, val refreshToken: String, val user: SessionUser)

    override fun load(backendUrl: String): SavedSession? = runCatching {
        val payload = AuthStorage.loadNuvioSession(backendUrl) ?: return null
        val stored = sessionJson.decodeFromString<Stored>(payload)
        SavedSession(stored.backendUrl, stored.refreshToken, stored.user.authState())
    }.getOrNull()

    override fun save(backendUrl: String, session: SavedSession?) {
        val payload = session?.let {
            val user = SessionUser(it.user.userId, requireNotNull(it.user.email))
            sessionJson.encodeToString(Stored.serializer(), Stored(backendUrl, it.refreshToken, user))
        }
        AuthStorage.saveNuvioSession(backendUrl, payload)
    }
}

private object NuvioSessionGateway : SessionGateway {
    @Serializable
    private class Tokens(
        @SerialName("access_token") val accessToken: String,
        @SerialName("refresh_token") val refreshToken: String,
        @SerialName("expires_in") val expiresIn: Long,
        val user: SessionUser,
    )

    override suspend fun authenticate(server: ServerConfiguration, credentials: Credentials): SessionGrant {
        val endpoint = when (credentials) {
            is Credentials.Email -> if (credentials.register) "signup" else "login"
            is Credentials.Device -> "tv-login/exchange"
        }
        val body = buildJsonObject {
            when (credentials) {
                is Credentials.Email -> {
                    put("email", credentials.email.trim())
                    put("password", credentials.password)
                }
                is Credentials.Device -> {
                    put("code", credentials.code)
                    put("device_nonce", credentials.nonce)
                }
            }
            put("device", nuvioDeviceMetadata())
        }
        return tokens(request(server, endpoint, body))
    }

    override suspend fun refresh(server: ServerConfiguration, refreshToken: String): SessionGrant = try {
        tokens(request(server, "refresh", tokenBody(refreshToken)))
    } catch (e: NuvioApiException) {
        if (e.status == 401 || e.status == 403) throw RefreshRejected(e)
        throw e
    }

    override suspend fun logout(server: ServerConfiguration, refreshToken: String) {
        request(server, "logout", tokenBody(refreshToken))
    }

    private fun tokenBody(token: String) = buildJsonObject { put("refresh_token", token) }

    private fun tokens(payload: String): SessionGrant {
        val response = runCatching { sessionJson.decodeFromString<Tokens>(payload) }
            .getOrElse { error("Invalid Nuvio session response") }
        return SessionGrant(response.accessToken, response.refreshToken, response.expiresIn, response.user.authState())
    }

    private suspend fun request(server: ServerConfiguration, endpoint: String, body: JsonObject) =
        NuvioApi.request("POST", "/v1/auth/$endpoint", body, authenticated = false, server = server)
}

private fun nuvioDeviceMetadata(): JsonObject {
    val metadata = currentDeviceClientMetadata()
    return buildJsonObject {
        put("installation_id", SyncClientIdentity.currentClientId())
        put("client_name", metadata.clientName)
        put("client_version", AppVersionConfig.VERSION_NAME)
        put("platform", metadata.platform)
        put("device_name", metadata.deviceName)
    }
}
