package com.nuvio.app.features.party

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

private fun <T> JsonElement.decode(serializer: KSerializer<T>): T? =
    runCatching { partyJson.decodeFromJsonElement(serializer, this) }.getOrNull()

private fun JsonObject.string(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull

private fun JsonElement.playback() = decode(PartyPlaybackPayload.serializer())?.toPlayback()

internal fun JsonObject.partyPresence() = decode(PartyPresencePayload.serializer())?.toPresence()

internal fun JsonObject.partySignal(event: String): PartySignal? = when (event) {
    "state" -> playback()?.let(PartySignal::State)
    "state_request" -> PartySignal.StateRequest(string("member_id"))
    "status" -> partyPresence()?.let(PartySignal::Status)
    "control" -> (get("host_only") as? JsonPrimitive)?.booleanOrNull?.let(PartySignal::Control)
    "member_joined" -> PartySignal.MemberJoined(string("member_id"))
    "member_left" -> PartySignal.MemberLeft(string("member_id"), string("reason") == "removed", string("host_member_id"))
    "ended" -> PartySignal.Ended(string("reason") == "disabled")
    "media" -> get("media")?.decode(PartyMediaPayload.serializer())?.let {
        PartySignal.Media(it.toMedia(), get("playback")?.playback())
    }
    "stream" -> PartySignal.Stream(string("member_id"), get("stream")?.decode(PartyStreamPayload.serializer())?.toStream())
    "chat" -> decode(PartyChatPayload.serializer())?.let { PartySignal.Chat(it.toMessage()) }
    else -> null
}

internal fun PartyPlayback.encodePlayback(): JsonObject =
    partyJson.encodeToJsonElement(PartyPlaybackPayload.serializer(), toPayload()).jsonObject

internal fun PartyPresence.encodePresence(): JsonObject =
    partyJson.encodeToJsonElement(PartyPresencePayload.serializer(), toPayload()).jsonObject

internal fun encodeSharedStream(memberId: String, stream: PartyStream?): JsonObject = buildJsonObject {
    put("member_id", memberId)
    put("stream", stream?.let { partyJson.encodeToJsonElement(PartyStreamPayload.serializer(), it.toPayload()) } ?: JsonNull)
}
