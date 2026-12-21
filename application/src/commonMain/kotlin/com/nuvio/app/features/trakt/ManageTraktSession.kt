package com.nuvio.app.features.trakt

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class TraktAuthMessage {
    AUTHORIZATION_DENIED,
    AUTHORIZATION_EXPIRED_RECONNECT,
    COMPLETE_SIGN_IN_BROWSER,
    CONNECTED_STATUS,
    DEVICE_AUTHORIZATION_EXPIRED,
    DEVICE_AUTHORIZATION_FAILED,
    DEVICE_AUTHORIZATION_STARTING,
    DEVICE_AUTHORIZATION_WAITING,
    DISCONNECTED_STATUS,
    INVALID_CALLBACK,
    INVALID_CALLBACK_STATE,
    INVALID_TOKEN_RESPONSE,
    MISSING_AUTH_CODE,
    MISSING_CREDENTIALS,
    SIGN_IN_COMPLETE_FAILED,
}

data class TraktAuthNotice(
    val isLoading: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

class TraktRefreshResult(val status: Int, val grant: TraktTokenGrant?)
class TraktAccountName(val username: String?, val slug: String?)
class TraktRedirect(val code: String?, val state: String?, val error: String?, val description: String?)

interface TraktSessionStore {
    fun load(profileId: Int): TraktSession
    fun save(profileId: Int, session: TraktSession)
}

interface TraktSignIn {
    fun hasRequiredCredentials(): Boolean
    fun newState(): String
    fun authorizationUrl(state: String): String
    fun readRedirect(url: String): TraktRedirect
    suspend fun requestDevice(): TraktDeviceChallenge?
    suspend fun pollDevice(code: String): TraktDeviceTokenResult
    suspend fun exchange(code: String): TraktTokenGrant?
    suspend fun refresh(token: String): TraktRefreshResult
    suspend fun revoke(token: String)
    suspend fun account(accessToken: String): TraktAccountName?
}

class ManageTraktSession(
    private val scope: CoroutineScope,
    private val remote: TraktSignIn,
    private val store: TraktSessionStore,
    private val activeProfile: () -> Int,
    private val nowMillis: () -> Long,
    private val useDeviceFlow: Boolean,
    private val activationUrl: String,
    private val text: (TraktAuthMessage) -> String,
    private val report: (String) -> Unit,
    private val publishState: (TraktSession, TraktAuthNotice) -> Unit,
) {
    private val refreshMutex = Mutex()
    private var notice = TraktAuthNotice()
    private var hasLoaded = false
    var currentProfileId: Int = 1
        private set
    private var profileGeneration: Long = 0L
    private var authState = TraktSession()
    private var devicePollingJob: Job? = null

    fun ensureLoaded(profileId: Int) {
        if (hasLoaded && currentProfileId == profileId) return
        loadFromDisk(profileId)
    }

    fun onProfileChanged(profileId: Int) {
        devicePollingJob?.cancel()
        loadFromDisk(profileId)
    }

    fun clearLocalState() {
        devicePollingJob?.cancel()
        hasLoaded = false
        currentProfileId = 1
        profileGeneration += 1L
        authState = TraktSession()
        publish()
    }

    fun onConnectRequested(profileId: Int = activeProfile()): String? {
        ensureLoaded(profileId)
        if (!remote.hasRequiredCredentials()) {
            publish(errorMessage = text(TraktAuthMessage.MISSING_CREDENTIALS))
            return null
        }

        if (useDeviceFlow) {
            return startDeviceAuthorization(profileId)
        }

        val oauthState = remote.newState()
        authState = authState.copy(
            pendingAuthorizationState = oauthState,
            pendingAuthorizationStartedAtMillis = nowMillis(),
        )
        persist(profileId)
        publish(
            statusMessage = text(TraktAuthMessage.COMPLETE_SIGN_IN_BROWSER),
            errorMessage = null,
        )

        return remote.authorizationUrl(oauthState)
    }

    fun pendingAuthorizationUrl(profileId: Int = activeProfile()): String? {
        ensureLoaded(profileId)
        if (useDeviceFlow) {
            return authState.pendingDeviceVerificationUrl
                ?.takeUnless { authState.deviceExpired(nowMillis()) }
        }
        val oauthState = authState.pendingAuthorizationState ?: return null
        return remote.authorizationUrl(oauthState)
    }

    fun onCancelAuthorization(profileId: Int = activeProfile()) {
        ensureLoaded(profileId)
        profileGeneration += 1L
        devicePollingJob?.cancel()
        clearPendingAuthorization()
        persist(profileId)
        publish(isLoading = false, statusMessage = null, errorMessage = null)
    }

    fun onAuthLaunchFailed(reason: String) {
        publish(errorMessage = reason)
    }

    fun onAuthCallbackReceived(callbackUrl: String) {
        val profileId = activeProfile()
        ensureLoaded(profileId)
        if (useDeviceFlow) return
        val generation = profileGeneration
        scope.launch {
            if (generation == profileGeneration) completeAuthorizationFromCallback(callbackUrl, profileId)
        }
    }

    suspend fun authorizedToken(profileId: Int = currentProfileId): String? {
        ensureLoaded(profileId)
        if (!authState.isAuthenticated) return null

        val hasValidToken = refreshTokenIfNeeded(force = false, profileId = profileId)
        if (!hasValidToken) return null

        val accessToken = authState.accessToken?.trim().orEmpty()
        if (accessToken.isBlank()) return null

        return accessToken
    }

    suspend fun refreshUserSettings(profileId: Int = currentProfileId): String? {
        ensureLoaded(profileId)
        val accessToken = authorizedToken(profileId) ?: return null
        val generation = profileGeneration
        val account = runCatching { remote.account(accessToken) }.onFailure { error ->
            if (error is CancellationException) throw error
            report("Failed to fetch Trakt user settings: ${error.message}")
        }.getOrNull() ?: return null
        if (generation != profileGeneration || profileId != currentProfileId) return null
        authState = authState.copy(username = account.username, userSlug = account.slug)
        persist(profileId)
        publish()
        return authState.username
    }

    fun onDisconnectRequested(profileId: Int = currentProfileId) {
        ensureLoaded(profileId)
        scope.launch {
            disconnect(profileId)
        }
    }

    private fun startDeviceAuthorization(profileId: Int): String? {
        val existingVerificationUrl = authState.pendingDeviceVerificationUrl
            ?.takeIf { authState.hasPendingDeviceAuthorization }
            ?.takeUnless { authState.deviceExpired(nowMillis()) }
        if (existingVerificationUrl != null) {
            publish(
                isLoading = false,
                statusMessage = text(TraktAuthMessage.DEVICE_AUTHORIZATION_WAITING),
                errorMessage = null,
            )
            startDevicePollingIfNeeded(profileId)
            return existingVerificationUrl
        }

        devicePollingJob?.cancel()
        clearPendingAuthorization()
        persist(profileId)
        publish(
            isLoading = true,
            statusMessage = text(TraktAuthMessage.DEVICE_AUTHORIZATION_STARTING),
            errorMessage = null,
        )
        val generation = profileGeneration
        scope.launch {
            requestDeviceAuthorization(profileId, generation)
        }
        return null
    }

    private suspend fun requestDeviceAuthorization(profileId: Int, generation: Long) {
        val response = runCatching {
            remote.requestDevice()
        }.onFailure { error ->
            if (error is CancellationException) throw error
            report("Failed to start Trakt device authorization: ${error.message}")
        }.getOrNull()
        if (currentProfileId != profileId || profileGeneration != generation) return

        val parsed = response
        val deviceCode = parsed?.deviceCode?.takeIf { it.isNotBlank() }
        val userCode = parsed?.userCode?.takeIf { it.isNotBlank() }
        val verificationUrl = parsed?.verificationUrl?.takeIf { it.isNotBlank() }
            ?: parsed?.verificationUri?.takeIf { it.isNotBlank() }
            ?: activationUrl
        if (deviceCode == null || userCode == null) {
            clearPendingAuthorization()
            persist(profileId)
            publish(
                isLoading = false,
                statusMessage = null,
                errorMessage = text(TraktAuthMessage.DEVICE_AUTHORIZATION_FAILED),
            )
            return
        }

        val now = nowMillis()
        val expiresInSeconds = parsed.expiresIn?.coerceAtLeast(1) ?: 600
        authState = authState.copy(
            pendingAuthorizationState = null,
            pendingAuthorizationStartedAtMillis = now,
            pendingDeviceCode = deviceCode,
            pendingDeviceUserCode = userCode,
            pendingDeviceVerificationUrl = verificationUrl,
            pendingDeviceIntervalSeconds = parsed.interval?.coerceAtLeast(1) ?: 5,
            pendingDeviceExpiresAtMillis = now + expiresInSeconds * 1_000L,
        )
        persist(profileId)
        publish(
            isLoading = false,
            statusMessage = text(TraktAuthMessage.DEVICE_AUTHORIZATION_WAITING),
            errorMessage = null,
        )
        startDevicePollingIfNeeded(profileId)
    }

    private fun startDevicePollingIfNeeded(profileId: Int = currentProfileId) {
        if (currentProfileId != profileId) return
        if (!useDeviceFlow || !authState.hasPendingDeviceAuthorization) return
        if (authState.deviceExpired(nowMillis())) {
            clearPendingAuthorization()
            persist(profileId)
            publish(
                isLoading = false,
                statusMessage = null,
                errorMessage = text(TraktAuthMessage.DEVICE_AUTHORIZATION_EXPIRED),
            )
            return
        }
        if (devicePollingJob?.isActive == true) return
        val deviceCode = authState.pendingDeviceCode ?: return
        val generation = profileGeneration
        devicePollingJob = scope.launch {
            pollDeviceAuthorization(deviceCode, profileId, generation)
        }
    }

    private suspend fun pollDeviceAuthorization(
        deviceCode: String,
        profileId: Int,
        generation: Long,
    ) {
        var intervalSeconds = authState.pendingDeviceIntervalSeconds?.coerceAtLeast(1) ?: 5
        while (true) {
            if (currentProfileId != profileId ||
                profileGeneration != generation ||
                !useDeviceFlow ||
                authState.pendingDeviceCode != deviceCode ||
                authState.isAuthenticated
            ) {
                return
            }
            if (authState.deviceExpired(nowMillis())) {
                clearPendingAuthorization()
                persist(profileId)
                publish(
                    isLoading = false,
                    statusMessage = null,
                    errorMessage = text(TraktAuthMessage.DEVICE_AUTHORIZATION_EXPIRED),
                )
                return
            }

            delay(intervalSeconds.coerceAtLeast(1) * 1_000L)
            if (authState.deviceExpired(nowMillis())) continue

            val result = try {
                remote.pollDevice(deviceCode)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                report("Failed to poll Trakt device authorization: ${error.message}")
                TraktDeviceTokenResult.Failed(null)
            }

            if (currentProfileId != profileId || generation != profileGeneration || authState.pendingDeviceCode != deviceCode) return
            when (result) {
                is TraktDeviceTokenResult.Authorized -> {
                    publish(isLoading = true, errorMessage = null)
                    completeAuthorizationWithToken(result.token, profileId)
                    return
                }

                TraktDeviceTokenResult.Pending -> {
                    publish(
                        isLoading = false,
                        statusMessage = text(TraktAuthMessage.DEVICE_AUTHORIZATION_WAITING),
                        errorMessage = null,
                    )
                }

                TraktDeviceTokenResult.SlowDown -> {
                    intervalSeconds += authState.pendingDeviceIntervalSeconds?.coerceAtLeast(1) ?: 5
                    publish(
                        isLoading = false,
                        statusMessage = text(TraktAuthMessage.DEVICE_AUTHORIZATION_WAITING),
                        errorMessage = null,
                    )
                }

                TraktDeviceTokenResult.Expired -> {
                    clearPendingAuthorization()
                    persist(profileId)
                    publish(
                        isLoading = false,
                        statusMessage = null,
                        errorMessage = text(TraktAuthMessage.DEVICE_AUTHORIZATION_EXPIRED),
                    )
                    return
                }

                TraktDeviceTokenResult.Denied -> {
                    clearPendingAuthorization()
                    persist(profileId)
                    publish(
                        isLoading = false,
                        statusMessage = null,
                        errorMessage = text(TraktAuthMessage.AUTHORIZATION_DENIED),
                    )
                    return
                }

                is TraktDeviceTokenResult.Failed -> {
                    clearPendingAuthorization()
                    persist(profileId)
                    publish(
                        isLoading = false,
                        statusMessage = null,
                        errorMessage = result.message
                            ?: text(TraktAuthMessage.SIGN_IN_COMPLETE_FAILED),
                    )
                    return
                }
            }
        }
    }

    private suspend fun completeAuthorizationFromCallback(
        callbackUrl: String,
        profileId: Int = currentProfileId,
    ) {
        publish(isLoading = true, errorMessage = null)

        val parsedUrl = runCatching { remote.readRedirect(callbackUrl) }
            .onFailure {
                report("Invalid Trakt callback URL: ${it.message}")
            }
            .getOrNull()

        if (parsedUrl == null) {
            clearPendingAuthorization()
            persist(profileId)
            publish(
                isLoading = false,
                errorMessage = text(TraktAuthMessage.INVALID_CALLBACK),
            )
            return
        }

        val errorCode = parsedUrl.error
        if (!errorCode.isNullOrBlank()) {
            val errorDescription = parsedUrl.description
                ?: text(TraktAuthMessage.AUTHORIZATION_DENIED)
            clearPendingAuthorization()
            persist(profileId)
            publish(
                isLoading = false,
                errorMessage = errorDescription,
            )
            return
        }

        val code = parsedUrl.code.orEmpty().trim()
        if (code.isBlank()) {
            clearPendingAuthorization()
            persist(profileId)
            publish(
                isLoading = false,
                errorMessage = text(TraktAuthMessage.MISSING_AUTH_CODE),
            )
            return
        }

        val expectedState = authState.pendingAuthorizationState
        val callbackState = parsedUrl.state.orEmpty().trim()
        if (!expectedState.isNullOrBlank() && callbackState != expectedState) {
            clearPendingAuthorization()
            persist(profileId)
            publish(
                isLoading = false,
                errorMessage = text(TraktAuthMessage.INVALID_CALLBACK_STATE),
            )
            return
        }

        exchangeAuthorizationCode(code, profileId)
    }

    private suspend fun exchangeAuthorizationCode(
        code: String,
        profileId: Int = currentProfileId,
    ) {
        val generation = profileGeneration
        val response = runCatching {
            remote.exchange(code)
        }.onFailure { error ->
            if (error is CancellationException) throw error
            report("Failed to exchange Trakt auth code: ${error.message}")
        }

        if (generation != profileGeneration || currentProfileId != profileId) return
        if (response.isFailure) {
            clearPendingAuthorization()
            persist(profileId)
            publish(isLoading = false, errorMessage = text(TraktAuthMessage.SIGN_IN_COMPLETE_FAILED))
            return
        }
        val parsed = response.getOrNull()
        if (parsed == null) {
            clearPendingAuthorization()
            persist(profileId)
            publish(isLoading = false, errorMessage = text(TraktAuthMessage.INVALID_TOKEN_RESPONSE))
            return
        }

        completeAuthorizationWithToken(parsed, profileId)
    }

    private suspend fun completeAuthorizationWithToken(
        parsed: TraktTokenGrant,
        profileId: Int = currentProfileId,
    ) {
        if (currentProfileId != profileId) return
        clearPendingAuthorization()
        authState = authState.copy(
            accessToken = parsed.accessToken,
            refreshToken = parsed.refreshToken,
            tokenType = parsed.tokenType,
            createdAt = parsed.createdAt,
            expiresIn = parsed.expiresIn,
        )
        persist(profileId)
        val generation = profileGeneration
        refreshUserSettings(profileId)
        if (generation != profileGeneration) return
        publish(
            isLoading = false,
            statusMessage = text(TraktAuthMessage.CONNECTED_STATUS),
            errorMessage = null,
        )
    }

    private suspend fun disconnect(profileId: Int = currentProfileId) {
        devicePollingJob?.cancel()
        publish(isLoading = true, errorMessage = null)

        val generation = profileGeneration
        val token = authState.accessToken?.takeIf { it.isNotBlank() }
        if (!token.isNullOrBlank() && remote.hasRequiredCredentials()) {
            runCatching {
                remote.revoke(token)
            }.onFailure { error ->
                if (error is CancellationException) throw error
                report("Failed to revoke Trakt token: ${error.message}")
            }
        }

        if (generation != profileGeneration || currentProfileId != profileId) return
        authState = TraktSession()
        persist(profileId)
        publish(
            isLoading = false,
            statusMessage = text(TraktAuthMessage.DISCONNECTED_STATUS),
            errorMessage = null,
        )
    }

    private suspend fun refreshTokenIfNeeded(
        force: Boolean,
        profileId: Int = currentProfileId,
    ): Boolean = refreshMutex.withLock {
        if (profileId != currentProfileId || !remote.hasRequiredCredentials()) return@withLock false
        val refreshToken = authState.refreshToken?.takeIf { it.isNotBlank() }
            ?: return@withLock false

        if (!force && !authState.needsRefresh(nowMillis())) {
            return@withLock true
        }

        val generation = profileGeneration
        val response = runCatching {
            remote.refresh(refreshToken)
        }.onFailure { error ->
            if (error is CancellationException) throw error
            report("Trakt token refresh transport failure: ${error.message}")
        }.getOrNull() ?: return@withLock false

        if (generation != profileGeneration || activeProfile() != profileId || authState.refreshToken != refreshToken) {
            return@withLock false
        }

        when (traktTokenRefreshResponseAction(response.status)) {
            TraktTokenRefreshResponseAction.INVALIDATE -> {
                report("Trakt rejected the refresh token with HTTP 400, clearing local credentials")
                invalidateCredentials(profileId)
                return@withLock false
            }

            TraktTokenRefreshResponseAction.TRANSIENT_FAILURE -> {
                report("Trakt token refresh failed with HTTP ${response.status}")
                return@withLock false
            }

            TraktTokenRefreshResponseAction.ACCEPT -> Unit
        }

        val parsed = response.grant ?: return@withLock false

        authState = authState.copy(
            accessToken = parsed.accessToken,
            refreshToken = parsed.refreshToken,
            tokenType = parsed.tokenType,
            createdAt = parsed.createdAt,
            expiresIn = parsed.expiresIn,
        )
        persist(profileId)
        publish()
        true
    }

    private fun invalidateCredentials(profileId: Int) {
        authState = TraktSession()
        persist(profileId)
        publish(
            isLoading = false,
            statusMessage = null,
            errorMessage = text(TraktAuthMessage.AUTHORIZATION_EXPIRED_RECONNECT),
        )
    }

    private fun loadFromDisk(profileId: Int) {
        devicePollingJob?.cancel()
        currentProfileId = profileId
        profileGeneration += 1L
        hasLoaded = true
        authState = store.load(profileId)
        publish(statusMessage = null, errorMessage = null)
        startDevicePollingIfNeeded(profileId)
    }

    private fun clearPendingAuthorization() {
        authState = authState.copy(
            pendingAuthorizationState = null,
            pendingAuthorizationStartedAtMillis = null,
            pendingDeviceCode = null,
            pendingDeviceUserCode = null,
            pendingDeviceVerificationUrl = null,
            pendingDeviceIntervalSeconds = null,
            pendingDeviceExpiresAtMillis = null,
        )
    }

    private fun publish(
        isLoading: Boolean = notice.isLoading,
        statusMessage: String? = notice.statusMessage,
        errorMessage: String? = notice.errorMessage,
    ) {
        notice = TraktAuthNotice(isLoading, statusMessage, errorMessage)
        publishState(authState, notice)
    }

    private fun persist(profileId: Int = currentProfileId) = store.save(profileId, authState)
}
