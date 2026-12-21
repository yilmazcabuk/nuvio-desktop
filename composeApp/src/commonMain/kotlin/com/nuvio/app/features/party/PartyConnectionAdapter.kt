package com.nuvio.app.features.party

import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal class PartyConnectionAdapter(private val channel: PartyChannel) : PartyConnection {
    override suspend fun open(
        scope: CoroutineScope,
        onMessage: (PartySignal) -> Unit,
        onConnected: (Boolean) -> Unit,
        onPresence: PartyPresenceChange?,
    ) {
        channel.open(
            scope = scope,
            onMessage = { event, payload -> payload.partySignal(event)?.let(onMessage) },
            onConnected = onConnected,
            onPresence = onPresence?.let { handler ->
                { joins, leaves -> handler(joins.mapValues { it.value.partyPresence() }, leaves.keys) }
            },
        )
    }

    override suspend fun track(presence: PartyPresence) = channel.track(presence.encodePresence())

    override suspend fun sendStatus(presence: PartyPresence) = channel.send("status", presence.encodePresence())

    override suspend fun sendPlayback(playback: PartyPlayback) = channel.send("state", playback.encodePlayback())

    override suspend fun sendStream(memberId: String, stream: PartyStream?) =
        channel.send("stream", encodeSharedStream(memberId, stream))

    override suspend fun requestState(memberId: String) =
        channel.send("state_request", buildJsonObject { put("member_id", memberId) })

    override suspend fun close() = channel.close()
}
