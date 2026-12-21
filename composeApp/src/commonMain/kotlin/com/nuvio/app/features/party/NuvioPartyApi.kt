package com.nuvio.app.features.party

import com.nuvio.app.core.network.NuvioApi
import com.nuvio.app.core.network.NuvioApiException
import io.ktor.http.encodeURLParameter
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put

internal class NuvioPartyApi(
    private val request: suspend (String, String, JsonObject?, Boolean) -> String = { method, path, body, authenticated ->
        NuvioApi.request(method, path, body, authenticated = authenticated)
    },
) {
    private val json = partyJson

    private suspend inline fun <reified T> get(path: String, authenticated: Boolean = false): T =
        json.decodeFromString(request("GET", "/v1/party/$path", null, authenticated))

    private suspend inline fun <reified T> send(
        method: String,
        path: String,
        deviceId: String? = null,
        content: JsonObjectBuilder.() -> Unit = {},
    ): T {
        val body = buildJsonObject {
            deviceId?.let { put("device_id", it) }
            content()
        }
        return json.decodeFromString(request(method, "/v1/party$path", body, true))
    }

    private suspend fun sendSnapshot(
        method: String,
        path: String,
        deviceId: String? = null,
        content: JsonObjectBuilder.() -> Unit = {},
    ): PartySnapshot = send<PartySnapshotPayload>(method, path, deviceId, content).toSnapshot()

    private fun partyPath(id: String) = "/${id.encodeURLPathPart()}"

    suspend fun enabled(): Boolean = get("enabled")

    suspend fun clock(): Long = get("clock")

    suspend fun preview(code: String): PartyPreview = get<PartyPreviewPayload>("preview/${code.encodeURLPathPart()}").toPreview()

    suspend fun create(identity: PartyIdentity, media: PartyMedia, playback: PartyPlayback?): PartySnapshot =
        sendSnapshot("POST", "") {
            put("identity", json.encodeToJsonElement(identity.toPayload()))
            put("media", json.encodeToJsonElement(media.toPayload()))
            playback?.let { put("playback", json.encodeToJsonElement(it.toPayload())) }
        }

    suspend fun join(code: String, identity: PartyIdentity): PartySnapshot =
        sendSnapshot("POST", "/join") {
            put("code", code)
            put("identity", json.encodeToJsonElement(identity.toPayload()))
        }

    suspend fun linkProfile(deviceId: String, profileIndex: Int, memberId: String?): PartySnapshot =
        sendSnapshot("POST", "/link-profile", deviceId) {
            put("profile_index", profileIndex)
            memberId?.let { put("member_id", it) }
        }

    suspend fun heartbeat(partyId: String, deviceId: String): PartySnapshot = try {
        sendSnapshot("POST", "${partyPath(partyId)}/heartbeat", deviceId)
    } catch (error: NuvioApiException) {
        if (error.status != 403) throw error
        PartySnapshot(error = "not_member")
    }

    suspend fun update(partyId: String, deviceId: String, media: PartyMedia?, playback: PartyPlayback?): PartySnapshot =
        sendSnapshot("PUT", partyPath(partyId), deviceId) {
            media?.let { put("media", json.encodeToJsonElement(it.toPayload())) }
            playback?.let { put("playback", json.encodeToJsonElement(it.toPayload())) }
        }

    suspend fun leave(partyId: String, deviceId: String): PartySnapshot =
        sendSnapshot("POST", "${partyPath(partyId)}/leave", deviceId)

    suspend fun end(partyId: String, deviceId: String): PartySnapshot =
        sendSnapshot("POST", "${partyPath(partyId)}/end", deviceId)

    suspend fun setHostOnly(partyId: String, deviceId: String, hostOnly: Boolean): PartySnapshot =
        sendSnapshot("PUT", "${partyPath(partyId)}/host-only", deviceId) { put("host_only", hostOnly) }

    suspend fun removeMember(partyId: String, deviceId: String, memberId: String): PartySnapshot =
        sendSnapshot("POST", "${partyPath(partyId)}/members/remove", deviceId) { put("member_id", memberId) }

    suspend fun sendMessage(partyId: String, deviceId: String, body: String, clientId: String): PartyChatSendResult =
        send("POST", "${partyPath(partyId)}/messages", deviceId) {
            put("body", body)
            put("client_id", clientId)
        }

    suspend fun listMessages(partyId: String, deviceId: String, after: Long?): PartyChatHistory {
        val query = "device_id=${deviceId.encodeURLParameter()}" + (after?.let { "&after=$it" } ?: "")
        return get("${partyId.encodeURLPathPart()}/messages?$query", authenticated = true)
    }
}
