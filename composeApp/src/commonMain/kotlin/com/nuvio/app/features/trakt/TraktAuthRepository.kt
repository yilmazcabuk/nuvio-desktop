package com.nuvio.app.features.trakt

import co.touchlab.kermit.Logger
import com.nuvio.app.features.addons.httpGetTextWithHeaders
import com.nuvio.app.features.addons.httpPostJsonWithHeaders
import com.nuvio.app.features.addons.httpRequestRaw
import com.nuvio.app.isDesktop
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.tracking.TrackingAuthProvider
import com.nuvio.app.features.tracking.TrackingCapability
import com.nuvio.app.features.tracking.TrackingProviderDescriptor
import com.nuvio.app.features.tracking.TrackingProviderId
import com.nuvio.app.features.tracking.TrackingProviderRegistry
import io.ktor.http.Url
import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.random.Random
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

object TraktAuthRepository : TrackingAuthProvider {
    private const val BASE_URL = "https://api.trakt.tv"
    private const val AUTHORIZE_URL = "https://trakt.tv/oauth/authorize"
    private const val DEVICE_ACTIVATE_URL = "https://trakt.tv/activate"
    private const val API_VERSION = "2"

    private val log = Logger.withTag("TraktAuth")
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _uiState = MutableStateFlow(TraktAuthUiState())
    val uiState: StateFlow<TraktAuthUiState> = _uiState.asStateFlow()

    private val _isAuthenticated = MutableStateFlow(false)
    override val isAuthenticated: StateFlow<Boolean> = _isAuthenticated.asStateFlow()

    override val descriptor = TrackingProviderDescriptor(
        id = TrackingProviderId.TRAKT,
        displayName = "Trakt",
        capabilities = setOf(
            TrackingCapability.AUTHENTICATION,
            TrackingCapability.LIBRARY_READ,
            TrackingCapability.LIBRARY_WRITE,
            TrackingCapability.WATCHED_READ,
            TrackingCapability.WATCHED_WRITE,
            TrackingCapability.PROGRESS_READ,
            TrackingCapability.PROGRESS_WRITE,
            TrackingCapability.SCROBBLE,
            TrackingCapability.COMMENTS,
            TrackingCapability.RECOMMENDATIONS,
        ),
    )

    private val store = object : TraktSessionStore {
        override fun load(profileId: Int): TraktSession {
            val payload = TraktAuthStorage.loadPayload(profileId).orEmpty().trim()
            if (payload.isEmpty()) return TraktSession()
            return runCatching { json.decodeFromString<TraktAuthState>(payload).toSession() }
                .getOrElse {
                    log.w { "Failed to parse Trakt auth payload: ${it.message}" }
                    TraktSession()
                }
        }

        override fun save(profileId: Int, session: TraktSession) {
            TraktAuthStorage.savePayload(profileId, json.encodeToString(session.toPayload()))
        }
    }

    private val gateway = object : TraktSignIn {
        override fun hasRequiredCredentials() = TraktAuthRepository.hasRequiredCredentials()
        override fun newState() = generateOauthState()
        override fun authorizationUrl(state: String) = buildAuthorizationUrl(state)

        override fun readRedirect(url: String): TraktRedirect {
            val params = Url(url).parameters
            return TraktRedirect(params["code"], params["state"], params["error"], params["error_description"])
        }

        override suspend fun requestDevice(): TraktDeviceChallenge? {
            val response = postTraktJson<TraktDeviceCodeResponse>(
                url = "$BASE_URL/oauth/device/code",
                body = json.encodeToString(TraktDeviceCodeRequest(TraktConfig.CLIENT_ID)),
            )
            val result = response.body?.takeIf { response.isSuccessful } ?: return null
            return TraktDeviceChallenge(
                deviceCode = result.deviceCode,
                userCode = result.userCode,
                verificationUrl = result.verificationUrl,
                verificationUri = result.verificationUri,
                expiresIn = result.expiresIn,
                interval = result.interval,
            )
        }

        override suspend fun pollDevice(code: String): TraktDeviceTokenResult {
            val response = postTraktJson<TraktTokenResponse>(
                url = "$BASE_URL/oauth/device/token",
                body = json.encodeToString(
                    TraktDeviceTokenRequest(code, TraktConfig.CLIENT_ID, TraktConfig.CLIENT_SECRET),
                ),
            )
            val error = if (response.isSuccessful) null else decodeTraktBody<TraktOAuthErrorResponse>(response.rawBody)
            return traktDeviceOutcome(
                response.status,
                response.body?.toGrant(),
                error?.errorDescription?.takeIf { it.isNotBlank() } ?: error?.error?.takeIf { it.isNotBlank() },
            )
        }

        override suspend fun exchange(code: String): TraktTokenGrant? {
            val request = TraktAuthorizationCodeRequest(
                code, TraktConfig.CLIENT_ID, TraktConfig.CLIENT_SECRET, TraktConfig.REDIRECT_URI,
            )
            val body = httpPostJsonWithHeaders(
                url = "$BASE_URL/oauth/token",
                body = json.encodeToString(request),
                headers = emptyMap(),
            )
            return decodeTraktBody<TraktTokenResponse>(body)?.toGrant()
        }

        override suspend fun refresh(token: String): TraktRefreshResult {
            val request = TraktRefreshTokenRequest(
                token, TraktConfig.CLIENT_ID, TraktConfig.CLIENT_SECRET, TraktConfig.REDIRECT_URI,
            )
            val response = postTraktJson<TraktTokenResponse>(
                url = "$BASE_URL/oauth/token",
                body = json.encodeToString(request),
            )
            return TraktRefreshResult(response.status, response.body?.toGrant())
        }

        override suspend fun revoke(token: String) {
            val request = TraktRevokeRequest(token, TraktConfig.CLIENT_ID, TraktConfig.CLIENT_SECRET)
            httpPostJsonWithHeaders(
                url = "$BASE_URL/oauth/revoke",
                body = json.encodeToString(request),
                headers = emptyMap(),
            )
        }

        override suspend fun account(accessToken: String): TraktAccountName? {
            val body = httpGetTextWithHeaders(
                url = "$BASE_URL/users/settings",
                headers = headers(accessToken),
            )
            val parsed = decodeTraktBody<TraktUserSettingsResponse>(body) ?: return null
            return TraktAccountName(parsed.user?.username, parsed.user?.ids?.slug)
        }
    }

    private val session: ManageTraktSession = ManageTraktSession(
        scope = scope,
        remote = gateway,
        store = store,
        activeProfile = { ProfileRepository.activeProfileId },
        nowMillis = TraktPlatformClock::nowEpochMs,
        useDeviceFlow = isDesktop,
        activationUrl = DEVICE_ACTIVATE_URL,
        text = { message ->
            localizedString(when (message) {
                TraktAuthMessage.AUTHORIZATION_DENIED -> Res.string.trakt_authorization_denied
                TraktAuthMessage.AUTHORIZATION_EXPIRED_RECONNECT -> Res.string.trakt_authorization_expired_reconnect
                TraktAuthMessage.COMPLETE_SIGN_IN_BROWSER -> Res.string.trakt_complete_sign_in_browser
                TraktAuthMessage.CONNECTED_STATUS -> Res.string.trakt_connected_status
                TraktAuthMessage.DEVICE_AUTHORIZATION_EXPIRED -> Res.string.trakt_device_authorization_expired
                TraktAuthMessage.DEVICE_AUTHORIZATION_FAILED -> Res.string.trakt_device_authorization_failed
                TraktAuthMessage.DEVICE_AUTHORIZATION_STARTING -> Res.string.trakt_device_authorization_starting
                TraktAuthMessage.DEVICE_AUTHORIZATION_WAITING -> Res.string.trakt_device_authorization_waiting
                TraktAuthMessage.DISCONNECTED_STATUS -> Res.string.trakt_disconnected_status
                TraktAuthMessage.INVALID_CALLBACK -> Res.string.trakt_invalid_callback
                TraktAuthMessage.INVALID_CALLBACK_STATE -> Res.string.trakt_invalid_callback_state
                TraktAuthMessage.INVALID_TOKEN_RESPONSE -> Res.string.trakt_invalid_token_response
                TraktAuthMessage.MISSING_AUTH_CODE -> Res.string.trakt_missing_auth_code
                TraktAuthMessage.MISSING_CREDENTIALS -> Res.string.trakt_missing_credentials
                TraktAuthMessage.SIGN_IN_COMPLETE_FAILED -> Res.string.trakt_sign_in_complete_failed
            })
        },
        report = { message -> log.w { message } },
        publishState = ::publish,
    )

    init {
        TrackingProviderRegistry.register(this)
    }

    override fun ensureLoaded() {
        ensureLoaded(ProfileRepository.activeProfileId)
    }

    override fun onProfileChanged() {
        onProfileChanged(ProfileRepository.activeProfileId)
    }

    fun ensureLoaded(profileId: Int) = session.ensureLoaded(profileId)
    fun onProfileChanged(profileId: Int) = session.onProfileChanged(profileId)

    override fun clearLocalState() {
        TraktWatchedShowSnapshotRepository.clear()
        session.clearLocalState()
    }

    override fun removeStoredProfile(profileId: Int) {
        TraktAuthStorage.removeProfile(profileId)
    }

    fun snapshot(profileId: Int = ProfileRepository.activeProfileId): TraktAuthUiState {
        ensureLoaded(profileId)
        return _uiState.value
    }

    fun hasRequiredCredentials(): Boolean =
        TraktConfig.CLIENT_ID.isNotBlank() && TraktConfig.CLIENT_SECRET.isNotBlank()

    fun onConnectRequested(profileId: Int = ProfileRepository.activeProfileId): String? =
        session.onConnectRequested(profileId)

    fun pendingAuthorizationUrl(profileId: Int = ProfileRepository.activeProfileId): String? =
        session.pendingAuthorizationUrl(profileId)

    fun onCancelAuthorization(profileId: Int = ProfileRepository.activeProfileId) = session.onCancelAuthorization(profileId)
    fun onCancelDeviceFlow(profileId: Int = ProfileRepository.activeProfileId) = onCancelAuthorization(profileId)
    fun onAuthLaunchFailed(reason: String) = session.onAuthLaunchFailed(reason)

    fun onAuthCallbackReceived(callbackUrl: String) {
        val profileId = ProfileRepository.activeProfileId
        ensureLoaded(profileId)
        if (isDesktop) return
        if (!callbackUrl.startsWith("${TraktConfig.REDIRECT_URI}?", ignoreCase = true) &&
            !callbackUrl.equals(TraktConfig.REDIRECT_URI, ignoreCase = true)
        ) {
            return
        }

        session.onAuthCallbackReceived(callbackUrl)
    }

    override fun handleAuthCallback(url: String): Boolean {
        if (!isTraktAuthCallback(url)) return false
        onAuthCallbackReceived(url)
        return true
    }

    private fun isTraktAuthCallback(url: String): Boolean =
        url == TraktConfig.REDIRECT_URI || url.startsWith("${TraktConfig.REDIRECT_URI}?")

    suspend fun authorizedHeaders(profileId: Int = session.currentProfileId): Map<String, String>? =
        session.authorizedToken(profileId)?.let(::headers)

    suspend fun refreshUserSettings(profileId: Int = session.currentProfileId) =
        session.refreshUserSettings(profileId)

    fun onDisconnectRequested(profileId: Int = session.currentProfileId) = session.onDisconnectRequested(profileId)

    private fun headers(accessToken: String) = mapOf(
        "trakt-api-version" to API_VERSION,
        "trakt-api-key" to TraktConfig.CLIENT_ID,
        "Authorization" to "Bearer $accessToken",
    )

    private fun publish(authState: TraktSession, notice: TraktAuthNotice) {
        val mode = when {
            authState.isAuthenticated -> TraktConnectionMode.CONNECTED
            authState.awaitingApproval(TraktPlatformClock.nowEpochMs()) -> TraktConnectionMode.AWAITING_APPROVAL
            else -> TraktConnectionMode.DISCONNECTED
        }
        _isAuthenticated.value = authState.isAuthenticated
        _uiState.value = TraktAuthUiState(
            mode = mode,
            credentialsConfigured = hasRequiredCredentials(),
            isLoading = notice.isLoading,
            username = authState.username,
            tokenExpiresAtMillis = authState.tokenExpiresAtMillis,
            pendingAuthorizationStartedAtMillis = authState.pendingAuthorizationStartedAtMillis,
            usesDeviceCodeFlow = isDesktop,
            pendingDeviceUserCode = authState.pendingDeviceUserCode,
            pendingDeviceVerificationUrl = authState.pendingDeviceVerificationUrl,
            pendingDeviceExpiresAtMillis = authState.pendingDeviceExpiresAtMillis,
            statusMessage = notice.statusMessage,
            errorMessage = notice.errorMessage,
        )
    }

    private fun buildAuthorizationUrl(state: String): String {
        val responseType = "code"
        val encodedClientId = TraktConfig.CLIENT_ID.encodeURLParameter()
        val encodedRedirectUri = TraktConfig.REDIRECT_URI.encodeURLParameter()
        val encodedState = state.encodeURLParameter()
        return "$AUTHORIZE_URL?response_type=$responseType&client_id=$encodedClientId&redirect_uri=$encodedRedirectUri&state=$encodedState"
    }

    private fun generateOauthState(): String {
        val nowPart = TraktPlatformClock.nowEpochMs().toString(16)
        val randomPart = Random.nextLong().toULong().toString(16)
        return "$nowPart$randomPart"
    }

    private suspend inline fun <reified T> postTraktJson(
        url: String,
        body: String,
    ): TraktApiResponse<T> {
        val response = httpRequestRaw(
            method = "POST",
            url = url,
            headers = mapOf(
                "Accept" to "application/json",
                "Content-Type" to "application/json",
            ),
            body = body,
        )
        return TraktApiResponse(
            status = response.status,
            body = decodeTraktBody<T>(response.body),
            rawBody = response.body,
        )
    }

    private inline fun <reified T> decodeTraktBody(body: String): T? {
        if (body.isBlank()) return null
        return try {
            json.decodeFromString<T>(body)
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

}

private fun TraktAuthState.toSession() = TraktSession(
    accessToken = accessToken,
    refreshToken = refreshToken,
    tokenType = tokenType,
    createdAt = createdAt,
    expiresIn = expiresIn,
    username = username,
    userSlug = userSlug,
    pendingAuthorizationState = pendingAuthorizationState,
    pendingAuthorizationStartedAtMillis = pendingAuthorizationStartedAtMillis,
    pendingDeviceCode = pendingDeviceCode,
    pendingDeviceUserCode = pendingDeviceUserCode,
    pendingDeviceVerificationUrl = pendingDeviceVerificationUrl,
    pendingDeviceIntervalSeconds = pendingDeviceIntervalSeconds,
    pendingDeviceExpiresAtMillis = pendingDeviceExpiresAtMillis,
)

private fun TraktSession.toPayload() = TraktAuthState(
    accessToken = accessToken,
    refreshToken = refreshToken,
    tokenType = tokenType,
    createdAt = createdAt,
    expiresIn = expiresIn,
    username = username,
    userSlug = userSlug,
    pendingAuthorizationState = pendingAuthorizationState,
    pendingAuthorizationStartedAtMillis = pendingAuthorizationStartedAtMillis,
    pendingDeviceCode = pendingDeviceCode,
    pendingDeviceUserCode = pendingDeviceUserCode,
    pendingDeviceVerificationUrl = pendingDeviceVerificationUrl,
    pendingDeviceIntervalSeconds = pendingDeviceIntervalSeconds,
    pendingDeviceExpiresAtMillis = pendingDeviceExpiresAtMillis,
)

private fun TraktTokenResponse.toGrant() = TraktTokenGrant(accessToken, refreshToken, tokenType, expiresIn, createdAt)

private data class TraktApiResponse<T>(
    val status: Int,
    val body: T?,
    val rawBody: String,
) {
    val isSuccessful: Boolean
        get() = status in 200..299
}

@Serializable
private data class TraktAuthorizationCodeRequest(
    @SerialName("code") val code: String,
    @SerialName("client_id") val clientId: String,
    @SerialName("client_secret") val clientSecret: String,
    @SerialName("redirect_uri") val redirectUri: String,
    @SerialName("grant_type") val grantType: String = "authorization_code",
)

@Serializable
private data class TraktDeviceCodeRequest(
    @SerialName("client_id") val clientId: String,
)

@Serializable
private data class TraktDeviceCodeResponse(
    @SerialName("device_code") val deviceCode: String? = null,
    @SerialName("user_code") val userCode: String? = null,
    @SerialName("verification_url") val verificationUrl: String? = null,
    @SerialName("verification_uri") val verificationUri: String? = null,
    @SerialName("expires_in") val expiresIn: Int? = null,
    val interval: Int? = null,
)

@Serializable
private data class TraktDeviceTokenRequest(
    val code: String,
    @SerialName("client_id") val clientId: String,
    @SerialName("client_secret") val clientSecret: String,
)

@Serializable
private data class TraktOAuthErrorResponse(
    val error: String? = null,
    @SerialName("error_description") val errorDescription: String? = null,
)

@Serializable
private data class TraktRefreshTokenRequest(
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("client_id") val clientId: String,
    @SerialName("client_secret") val clientSecret: String,
    @SerialName("redirect_uri") val redirectUri: String,
    @SerialName("grant_type") val grantType: String = "refresh_token",
)

@Serializable
private data class TraktRevokeRequest(
    @SerialName("token") val token: String,
    @SerialName("client_id") val clientId: String,
    @SerialName("client_secret") val clientSecret: String,
)

@Serializable
private data class TraktTokenResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("token_type") val tokenType: String,
    @SerialName("expires_in") val expiresIn: Int,
    @SerialName("created_at") val createdAt: Long,
)

@Serializable
private data class TraktUserSettingsResponse(
    val user: TraktUserDto? = null,
)

@Serializable
private data class TraktUserDto(
    val username: String? = null,
    val ids: TraktUserIdsDto? = null,
)

@Serializable
private data class TraktUserIdsDto(
    val slug: String? = null,
)

private fun localizedString(resource: StringResource): String = runBlocking { getString(resource) }
