package com.nuvio.app.features.debrid

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.TimeSource

@Serializable
private class StoredDebridAuthorization(
    val providerId: String,
    val deviceCode: String,
    val userCode: String,
    val verificationUrl: String,
    val friendlyVerificationUrl: String,
    val intervalSeconds: Int,
    val expiresAt: String?,
) {
    fun session() = DebridDeviceAuthorization(
        providerId, deviceCode, userCode, verificationUrl, friendlyVerificationUrl, intervalSeconds, expiresAt,
    )
}

internal object DebridSignIn {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    val validateKey = ValidateDebridKey { providerId, key ->
        DebridCredentialValidator.validateProvider(providerId, key)
    }

    val device = AuthorizeDebridDevice(
        time = TimeSource.Monotonic,
        load = { providerId ->
            DebridSettingsStorage.loadPendingDeviceAuthorization(providerId)
                ?.let { payload -> runCatching { json.decodeFromString<StoredDebridAuthorization>(payload).session() }.getOrNull() }
        },
        save = { session ->
            val stored = with(session) {
                StoredDebridAuthorization(
                    providerId, deviceCode, userCode, verificationUrl, friendlyVerificationUrl, intervalSeconds, expiresAt,
                )
            }
            DebridSettingsStorage.savePendingDeviceAuthorization(session.providerId, json.encodeToString(stored))
        },
        clear = DebridSettingsStorage::clearPendingDeviceAuthorization,
        start = { providerId -> DebridProviderApis.apiFor(providerId)?.startDeviceAuthorization("Nuvio") },
        redeem = { providerId, code ->
            DebridProviderApis.apiFor(providerId)?.redeemDeviceAuthorization(code)
                ?: DebridDeviceAuthorizationTokenResult.Unsupported
        },
    )
}
