package com.nuvio.app.features.profiles

import com.nuvio.app.core.network.NuvioApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put

internal class NuvioProfileApi(
    private val request: suspend (String, String, JsonElement?) -> String = { method, path, body ->
        NuvioApi.request(method, path, body)
    },
) {
    // Explicit nulls clear an existing avatar or background. Omitted fields preserve them.
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    suspend fun profiles(userId: String): List<NuvioProfile> =
        json.decodeFromString<List<ProfileRecord>>(request("GET", "/v1/profiles", null))
            .map { it.toDomain().copy(userId = userId) }

    suspend fun locks(): List<ProfileLockState> =
        json.decodeFromString(request("GET", "/v1/profiles", null))

    suspend fun upsert(profile: ProfilePushPayload) {
        request("PUT", "/v1/profiles", buildJsonObject {
            put("profiles", json.encodeToJsonElement(listOf(profile)))
        })
    }

    suspend fun delete(profileIndex: Int) {
        request("DELETE", "/v1/profiles/$profileIndex", null)
    }

    suspend fun verifyPin(profileIndex: Int, pin: String): PinVerifyResult {
        val body = buildJsonObject { put("pin", pin) }
        return json.decodeFromString<PinVerifyResponse>(request("POST", "/v1/profiles/$profileIndex/pin/verify", body)).toDomain()
    }

    suspend fun setPin(profileIndex: Int, pin: String, currentPin: String?) {
        request("PUT", "/v1/profiles/$profileIndex/pin", buildJsonObject {
            put("new_pin", pin)
            currentPin?.let { put("current_pin", it) }
        })
    }

    suspend fun clearPin(profileIndex: Int, currentPin: String?) {
        request("POST", "/v1/profiles/$profileIndex/pin/clear", buildJsonObject {
            currentPin?.let { put("current_pin", it) }
        })
    }

    suspend fun resetPin(profileIndex: Int, accountPassword: String) {
        request("POST", "/v1/profiles/$profileIndex/pin/reset", buildJsonObject {
            put("account_password", accountPassword)
        })
    }
}
