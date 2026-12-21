package com.nuvio.app.features.simkl

interface SimklPinFields {
    val result: String?
    val deviceCode: String?
    val userCode: String?
    val verificationUri: String?
    val verificationUrl: String?
    val expiresIn: Long?
    val interval: Int?
    val accessToken: String?
}

data class SimklPendingPinAuthorization(
    val userCode: String,
    val verificationUrl: String,
    val intervalSeconds: Int,
    val expiresAtEpochMs: Long,
)

sealed interface SimklPinPollResult {
    data class Authorized(val accessToken: String) : SimklPinPollResult
    data object Pending : SimklPinPollResult
    data object Gone : SimklPinPollResult
    data object Failed : SimklPinPollResult
}

fun SimklPinFields.toPendingAuthorization(
    nowEpochMs: Long,
): SimklPendingPinAuthorization? {
    if (!result.equals("OK", ignoreCase = true)) return null
    val code = userCode?.trim()?.takeIf(String::isNotEmpty) ?: return null
    val url = verificationUri?.trim()?.takeIf(String::isNotEmpty)
        ?: verificationUrl?.trim()?.takeIf(String::isNotEmpty)
        ?: return null
    val lifetimeSeconds = expiresIn?.coerceAtLeast(1L) ?: 900L
    return SimklPendingPinAuthorization(
        userCode = code,
        verificationUrl = url,
        intervalSeconds = interval?.coerceAtLeast(1) ?: 5,
        expiresAtEpochMs = nowEpochMs + lifetimeSeconds * 1_000L,
    )
}

fun SimklPinFields.toPollResult(): SimklPinPollResult = when {
    !deviceCode.isNullOrBlank() -> SimklPinPollResult.Gone
    result.equals("OK", ignoreCase = true) && !accessToken.isNullOrBlank() ->
        SimklPinPollResult.Authorized(accessToken.orEmpty().trim())
    result.equals("KO", ignoreCase = true) -> SimklPinPollResult.Pending
    else -> SimklPinPollResult.Failed
}

fun isSimklPinAuthorizationExpired(
    expiresAtEpochMs: Long?,
    nowEpochMs: Long,
): Boolean = expiresAtEpochMs == null || nowEpochMs >= expiresAtEpochMs
