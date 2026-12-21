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
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

sealed interface DeviceLinkAuthState {
    data object Idle : DeviceLinkAuthState
    data object Starting : DeviceLinkAuthState
    data class Waiting(
        val code: String,
        val verificationUrl: String?,
        val isCompleting: Boolean = false,
    ) : DeviceLinkAuthState
    data class Failed(val reason: DeviceLinkAuthFailure) : DeviceLinkAuthState
}

enum class DeviceLinkAuthFailure {
    Start,
    Expired,
    Complete,
}

object DeviceLinkAuthRepository {
    private const val maxConsecutivePollFailures = 3
    private const val maxPollAttempts = 120
    private const val officialLinkUrl = "https://nuvio.tv/link"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val log = Logger.withTag("DeviceLinkAuthRepository")
    private val json = Json { ignoreUnknownKeys = true }
    private val _state = MutableStateFlow<DeviceLinkAuthState>(DeviceLinkAuthState.Idle)
    val state: StateFlow<DeviceLinkAuthState> = _state.asStateFlow()
    private var activeJob: Job? = null

    @OptIn(ExperimentalUuidApi::class)
    fun start() {
        if (_state.value is DeviceLinkAuthState.Starting || _state.value is DeviceLinkAuthState.Waiting) return

        activeJob?.cancel()
        activeJob = scope.launch {
            _state.value = DeviceLinkAuthState.Starting
            val configuration = ServerConfigurationRepository.active.value
            try {
                check(configuration.capabilities.tvLogin)
                val session = startSession(
                    configuration = configuration,
                    nonce = Uuid.random().toString(),
                    deviceName = currentDeviceClientMetadata().deviceName,
                )
                _state.value = DeviceLinkAuthState.Waiting(
                    code = session.userCode,
                    verificationUrl = session.verificationUriComplete,
                )
                pollAndComplete(configuration, session)
            } catch (error: CancellationException) {
                throw error
            } catch (error: DeviceLinkAuthException) {
                log.w(error) { "Device link sign-in stopped" }
                _state.value = DeviceLinkAuthState.Failed(error.reason)
            } catch (error: Throwable) {
                log.w(error) { "Device link sign-in failed" }
                _state.value = DeviceLinkAuthState.Failed(DeviceLinkAuthFailure.Start)
            }
        }
    }

    fun cancel() {
        activeJob?.cancel()
        activeJob = null
        _state.value = DeviceLinkAuthState.Idle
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

    private suspend fun pollAndComplete(server: ServerConfiguration, session: DeviceLinkStartResponse) {
        var pollAttempts = 0
        var consecutiveFailures = 0
        val intervalMillis = session.pollIntervalSeconds.coerceIn(2, 10) * 1_000L

        while (currentCoroutineContext().isActive && pollAttempts < maxPollAttempts) {
            delay(intervalMillis)
            pollAttempts += 1
            if (ServerConfigurationRepository.active.value != server) return
            val poll = try {
                pollSession(server, session)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                if (error is NuvioApiException && error.status == 404) {
                    throw DeviceLinkAuthException(DeviceLinkAuthFailure.Expired)
                }
                consecutiveFailures += 1
                if (consecutiveFailures >= maxConsecutivePollFailures) throw error
                continue
            }
            consecutiveFailures = 0

            when (poll.status.trim().lowercase()) {
                "pending" -> Unit
                "approved" -> {
                    _state.value = DeviceLinkAuthState.Waiting(
                        code = session.userCode,
                        verificationUrl = session.verificationUriComplete,
                        isCompleting = true,
                    )
                    completeSession(server, session)
                    return
                }
                else -> throw DeviceLinkAuthException(DeviceLinkAuthFailure.Expired)
            }
        }

        throw DeviceLinkAuthException(DeviceLinkAuthFailure.Expired)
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

internal fun formatDeviceLinkCode(value: String): String {
    val normalized = value.uppercase().filter { it.isLetterOrDigit() }.take(6)
    return if (normalized.length <= 3) normalized else "${normalized.take(3)}-${normalized.drop(3)}"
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

private class DeviceLinkAuthException(
    val reason: DeviceLinkAuthFailure,
    cause: Throwable? = null,
) : Exception(reason.name, cause)
