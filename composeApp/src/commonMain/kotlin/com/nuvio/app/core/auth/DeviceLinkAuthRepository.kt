package com.nuvio.app.core.auth

import com.nuvio.app.core.auth.application.Credentials
import co.touchlab.kermit.Logger
import com.nuvio.app.core.network.NuvioApi
import com.nuvio.app.core.network.NuvioApiException
import com.nuvio.app.core.network.ServerConfiguration
import com.nuvio.app.core.network.ServerConfigurationRepository
import com.nuvio.app.core.network.SupabaseProvider
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.user.UserInfo
import io.github.jan.supabase.auth.user.UserSession
import io.github.jan.supabase.functions.functions
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import io.ktor.client.statement.bodyAsText
import io.ktor.http.encodeURLParameter
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

object DeviceLinkAuthRepository {
    private const val officialLinkUrl = "https://nuvio.tv/link"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val log = Logger.withTag("DeviceLinkAuthRepository")
    private val json = Json { ignoreUnknownKeys = true }
    private val link = LinkDevice(scope, ::requestChallenge) { error ->
        log.w(error) { "Device link sign-in stopped" }
    }
    val state = link.state

    fun start() = link.start()

    fun cancel() = link.cancel()

    @OptIn(ExperimentalUuidApi::class)
    private suspend fun requestChallenge(): DeviceChallenge {
        val server = ServerConfigurationRepository.active.value
        check(server.capabilities.tvLogin)
        val session = startSession(
            configuration = server,
            nonce = Uuid.random().toString(),
            deviceName = currentDeviceClientMetadata().deviceName,
        )
        return DeviceChallenge(
            code = session.userCode,
            verificationUrl = session.verificationUriComplete,
            pollIntervalSeconds = session.pollIntervalSeconds,
            isCurrent = { ServerConfigurationRepository.active.value == server },
            poll = { pollStatus(server, session) },
            complete = { completeSession(server, session) },
        )
    }

    private suspend fun pollStatus(server: ServerConfiguration, session: DeviceLinkStartResponse): DeviceLinkStatus =
        try {
            when (pollSession(server, session).status.trim().lowercase()) {
                "pending" -> DeviceLinkStatus.Pending
                "approved" -> DeviceLinkStatus.Approved
                else -> DeviceLinkStatus.Expired
            }
        } catch (error: NuvioApiException) {
            if (error.status == 404) DeviceLinkStatus.Expired else throw error
        }

    private suspend fun startSession(
        configuration: ServerConfiguration,
        nonce: String,
        deviceName: String,
    ): DeviceLinkStartResponse {
        if (configuration.isNuvioApi) {
            val body = NuvioApi.request(
                "POST", "/v1/auth/tv-login/start", buildJsonObject { put("device_name", deviceName) },
                authenticated = false, server = configuration,
            )
            val challenge = runCatching { json.decodeFromString<NuvioDeviceChallenge>(body) }
                .getOrNull()?.takeIf { it.code.isNotBlank() && it.deviceNonce.isNotBlank() }
                ?: throw DeviceLinkAuthException(DeviceLinkAuthFailure.Start)
            // The native server supplies the nonce and a complete XXXX-XXXX code, but no web link.
            return DeviceLinkStartResponse(
                deviceCode = challenge.code,
                userCode = challenge.code,
                verificationUriComplete = null,
                pollIntervalSeconds = challenge.pollIntervalSeconds,
                nonce = challenge.deviceNonce,
            )
        }
        val params = buildJsonObject {
            put("p_device_nonce", nonce)
            put("p_redirect_base_url", configuration.deviceLinkUrl())
            put("p_device_name", deviceName)
            put("p_device_type", "mobile")
        }
        return SupabaseProvider.client.postgrest
            .rpc("start_device_login_session", params)
            .decodeList<DeviceLinkStartResponse>()
            .firstOrNull()
            ?.takeIf {
                it.deviceCode.isNotBlank() &&
                    it.userCode.isNotBlank() &&
                    !it.verificationUriComplete.isNullOrBlank()
            }
            ?.let { it.copy(userCode = formatDeviceLinkCode(it.userCode), nonce = nonce) }
            ?: throw DeviceLinkAuthException(DeviceLinkAuthFailure.Start)
    }

    private suspend fun pollSession(server: ServerConfiguration, session: DeviceLinkStartResponse): DeviceLinkPollResponse {
        if (server.isNuvioApi) {
            val query = "code=${session.deviceCode.encodeURLParameter()}&device_nonce=${session.nonce.encodeURLParameter()}"
            val body = NuvioApi.request(
                "GET", "/v1/auth/tv-login/poll?$query", authenticated = false, server = server,
            )
            return json.decodeFromString<DeviceLinkPollResponse>(body)
        }
        val params = buildJsonObject {
            put("p_code", session.deviceCode)
            put("p_device_nonce", session.nonce)
        }
        return SupabaseProvider.client.postgrest
            .rpc("poll_tv_login_session", params)
            .decodeList<DeviceLinkPollResponse>()
            .firstOrNull()
            ?: throw DeviceLinkAuthException(DeviceLinkAuthFailure.Complete)
    }

    private suspend fun completeSession(server: ServerConfiguration, session: DeviceLinkStartResponse) {
        try {
            if (server.isNuvioApi) {
                AuthRepository.authenticateNuvio(server, Credentials.Device(session.deviceCode, session.nonce))
                return
            }
            val payload = buildJsonObject {
                put("code", session.deviceCode)
                put("device_nonce", session.nonce)
            }
            val response = SupabaseProvider.client.functions.invoke("tv-logins-exchange", payload)
            val result = json.decodeFromString<DeviceLinkExchangeResponse>(response.bodyAsText())
            val user = result.user ?: SupabaseProvider.client.auth.retrieveUser(result.accessToken)
            val expiresIn = requireNotNull(result.expiresIn?.takeIf { it > 0L })
            SupabaseProvider.client.auth.importSession(
                UserSession(
                    accessToken = result.accessToken,
                    refreshToken = result.refreshToken,
                    expiresIn = expiresIn,
                    tokenType = result.tokenType?.takeIf { it.isNotBlank() } ?: "bearer",
                    user = user,
                ),
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            throw DeviceLinkAuthException(DeviceLinkAuthFailure.Complete, error)
        }
    }

    private fun ServerConfiguration.deviceLinkUrl(): String =
        if (isCustom) "${backendUrl.trimEnd('/')}/link" else officialLinkUrl
}

@Serializable
private data class DeviceLinkStartResponse(
    @SerialName("device_code") val deviceCode: String,
    @SerialName("user_code") val userCode: String,
    @SerialName("verification_uri_complete") val verificationUriComplete: String?,
    @SerialName("poll_interval_seconds") val pollIntervalSeconds: Int = 3,
    @kotlinx.serialization.Transient val nonce: String = "",
)

@Serializable
private class NuvioDeviceChallenge(
    val code: String,
    @SerialName("device_nonce") val deviceNonce: String,
    @SerialName("poll_interval_seconds") val pollIntervalSeconds: Int,
)

@Serializable
private data class DeviceLinkPollResponse(
    val status: String,
)

@Serializable
private data class DeviceLinkExchangeResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("token_type") val tokenType: String? = null,
    @SerialName("expires_in") val expiresIn: Long? = null,
    val user: UserInfo? = null,
)
