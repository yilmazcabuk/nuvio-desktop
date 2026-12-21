package com.nuvio.app.core.sync

import com.nuvio.app.core.network.NuvioApi
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

internal enum class NuvioSyncResource(
    val path: String,
    val cursor: String,
    val collection: String = "items",
    val row: String = "item",
) {
    Library("library", "library_event_id"),
    Watched("watched", "watched_items_event_id"),
    Progress("watch-progress", "watch_progress_event_id", "entries", "entry"),
}

/** Adapts the v1 HTTP sync envelopes to the row models already used by the repositories. */
internal class NuvioSyncApi(
    private val resource: NuvioSyncResource,
    private val request: suspend (String, String, JsonElement?) -> String = { method, path, body ->
        NuvioApi.request(method, path, body)
    },
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private fun path(profileId: Int) = "/v1/sync/profiles/$profileId/${resource.path}"

    private suspend fun get(path: String): JsonObject =
        json.parseToJsonElement(request("GET", path, null)).jsonObject

    suspend fun cursor(profileId: Int): Long {
        val profiles = get("/v1/sync/overview").getValue("profiles").jsonArray
        val profile = profiles.firstOrNull { it.jsonObject.getValue("profile_index").jsonPrimitive.int == profileId }
            ?: return 0L
        return profile.jsonObject.getValue(resource.cursor).jsonPrimitive.long
    }

    suspend inline fun <reified T> snapshot(profileId: Int): List<T> =
        json.decodeFromJsonElement(get(path(profileId)).getValue(resource.collection))

    suspend inline fun <reified T> deltas(profileId: Int, sinceEventId: Long, limit: Int): List<T> {
        val page = get("${path(profileId)}/deltas?since_event_id=$sinceEventId&limit=$limit")
        return page.getValue("events").jsonArray.map { element ->
            val event = element.jsonObject
            val row = buildJsonObject {
                event.getValue(resource.row).jsonObject.forEach { (key, value) -> put(key, value) }
                put("event_id", event.getValue("event_id"))
                put("operation", event.getValue("operation"))
            }
            json.decodeFromJsonElement<T>(row)
        }
    }

    suspend inline fun <reified T> mutate(profileId: Int, values: Collection<T>, delete: Boolean = false) {
        require(!delete || resource == NuvioSyncResource.Watched)
        val endpoint = path(profileId) + if (delete) "/delete" else ""
        // The server limits both upserts and watched deletions to 500 records.
        for (batch in values.chunked(500)) {
            val body = buildJsonObject { put(resource.collection, json.encodeToJsonElement(batch)) }
            request(if (delete) "POST" else "PUT", endpoint, body)
        }
    }

    suspend fun deleteByKey(profileId: Int, keys: Collection<String>) {
        require(resource != NuvioSyncResource.Watched)
        for (key in keys.distinct()) {
            request("DELETE", "${path(profileId)}/${key.encodeURLPathPart()}", null)
        }
    }
}
