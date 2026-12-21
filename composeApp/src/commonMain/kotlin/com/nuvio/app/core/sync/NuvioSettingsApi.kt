package com.nuvio.app.core.sync

import com.nuvio.app.core.network.NuvioApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject

internal object NuvioSettingsApi {
    suspend fun load(profileId: Int, platform: String): JsonObject? {
        val response = NuvioApi.request("GET", "/v1/sync/profiles/$profileId/settings/$platform")
        // The API returns an empty object when no settings have been saved yet.
        return Json.parseToJsonElement(response).jsonObject.getValue("settings").jsonObject.takeIf { it.isNotEmpty() }
    }

    suspend fun save(profileId: Int, platform: String, settings: JsonElement) {
        NuvioApi.request("PUT", "/v1/sync/profiles/$profileId/settings/$platform", buildJsonObject {
            put("settings", settings)
        })
    }
}
