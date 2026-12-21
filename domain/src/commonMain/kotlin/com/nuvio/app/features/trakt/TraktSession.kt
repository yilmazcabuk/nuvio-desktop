package com.nuvio.app.features.trakt

data class TraktSession(
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val tokenType: String? = null,
    val createdAt: Long? = null,
    val expiresIn: Int? = null,
    val username: String? = null,
    val userSlug: String? = null,
    val pendingAuthorizationState: String? = null,
    val pendingAuthorizationStartedAtMillis: Long? = null,
    val pendingDeviceCode: String? = null,
    val pendingDeviceUserCode: String? = null,
    val pendingDeviceVerificationUrl: String? = null,
    val pendingDeviceIntervalSeconds: Int? = null,
    val pendingDeviceExpiresAtMillis: Long? = null,
) {
    val isAuthenticated: Boolean
        get() = !accessToken.isNullOrBlank() && !refreshToken.isNullOrBlank()

    val hasPendingDeviceAuthorization: Boolean
        get() = !pendingDeviceCode.isNullOrBlank() &&
            !pendingDeviceUserCode.isNullOrBlank() &&
            !pendingDeviceVerificationUrl.isNullOrBlank()

    val tokenExpiresAtMillis: Long?
        get() = createdAt?.let { created -> expiresIn?.let { (created + it) * 1_000L } }

    fun needsRefresh(nowMillis: Long): Boolean {
        val created = createdAt ?: return true
        val lifetime = expiresIn ?: return true
        return nowMillis / 1_000L >= created + lifetime - 60
    }

    fun deviceExpired(nowMillis: Long): Boolean =
        pendingDeviceExpiresAtMillis?.let { nowMillis >= it } ?: false

    fun awaitingApproval(nowMillis: Long): Boolean =
        !pendingAuthorizationState.isNullOrBlank() || (hasPendingDeviceAuthorization && !deviceExpired(nowMillis))

    override fun toString(): String = "TraktSession(authenticated=$isAuthenticated)"
}

class TraktDeviceChallenge(
    val deviceCode: String? = null,
    val userCode: String? = null,
    val verificationUrl: String? = null,
    val verificationUri: String? = null,
    val expiresIn: Int? = null,
    val interval: Int? = null,
)

class TraktTokenGrant(
    val accessToken: String,
    val refreshToken: String,
    val tokenType: String,
    val expiresIn: Int,
    val createdAt: Long,
)

enum class TraktTokenRefreshResponseAction {
    ACCEPT,
    INVALIDATE,
    TRANSIENT_FAILURE,
}

fun traktTokenRefreshResponseAction(status: Int): TraktTokenRefreshResponseAction = when {
    status == 400 -> TraktTokenRefreshResponseAction.INVALIDATE
    status in 200..299 -> TraktTokenRefreshResponseAction.ACCEPT
    else -> TraktTokenRefreshResponseAction.TRANSIENT_FAILURE
}

sealed interface TraktDeviceTokenResult {
    data class Authorized(val token: TraktTokenGrant) : TraktDeviceTokenResult
    data object Pending : TraktDeviceTokenResult
    data object SlowDown : TraktDeviceTokenResult
    data object Expired : TraktDeviceTokenResult
    data object Denied : TraktDeviceTokenResult
    data class Failed(val message: String?) : TraktDeviceTokenResult
}

fun traktDeviceOutcome(status: Int, grant: TraktTokenGrant?, errorMessage: String?): TraktDeviceTokenResult =
    when {
        status in 200..299 && grant != null -> TraktDeviceTokenResult.Authorized(grant)
        status == 400 -> TraktDeviceTokenResult.Pending
        status == 410 -> TraktDeviceTokenResult.Expired
        status == 418 -> TraktDeviceTokenResult.Denied
        status == 429 -> TraktDeviceTokenResult.SlowDown
        else -> TraktDeviceTokenResult.Failed(errorMessage)
    }
