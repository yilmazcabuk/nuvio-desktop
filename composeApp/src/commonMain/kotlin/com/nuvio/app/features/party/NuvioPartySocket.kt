package com.nuvio.app.features.party

import com.nuvio.app.core.auth.NuvioSession
import com.nuvio.app.core.network.ServerConfiguration
import com.nuvio.app.core.network.ServerConfigurationRepository
import com.nuvio.app.core.network.createApiHttpClient
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.bearerAuth
import io.ktor.http.encodeURLParameter
import io.ktor.http.encodeURLPathPart
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal class NuvioPartySocket(
    private val server: ServerConfiguration,
    partyId: String,
    memberId: String,
    private val events: List<String>,
) {
    private val url = socketUrl(server, partyId, memberId)
    private var socket: DefaultClientWebSocketSession? = null
    val isConnected: Boolean get() = socket != null

    suspend fun run(
        onMessage: (String, JsonObject) -> Unit,
        onConnected: (Boolean) -> Unit,
        onPresence: PartyPresenceHandler?,
    ) {
        while (currentCoroutineContext().isActive && ServerConfigurationRepository.active.value == server) {
            try {
                val token = NuvioSession.accessToken(server)
                client.webSocket(url, request = { bearerAuth(token) }) {
                    socket = this
                    onConnected(true)
                    for (frame in incoming) {
                        if (server != ServerConfigurationRepository.active.value) break
                        if (frame is Frame.Text) receive(frame.readText(), onMessage, onPresence)
                    }
                }
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
            } finally {
                socket = null
                onConnected(false)
            }
            delay(3_000)
        }
    }

    internal fun receive(text: String, onMessage: (String, JsonObject) -> Unit, onPresence: PartyPresenceHandler?) {
        val frame = runCatching { PartyApi.json.decodeFromString<Incoming>(text) }.getOrNull() ?: return
        when (frame.type) {
            "broadcast" -> {
                val event = frame.event ?: return
                if (event in events) onMessage(event, frame.payload ?: return)
            }
            "presence" -> frame.data?.let { onPresence?.invoke(it.joins, it.leaves) }
        }
    }

    suspend fun send(event: String?, payload: JsonObject) {
        if (server != ServerConfigurationRepository.active.value) return
        socket?.send(Frame.Text(outgoing(event, payload).toString()))
    }

    @Serializable
    private data class Incoming(
        val type: String,
        val event: String? = null,
        val payload: JsonObject? = null,
        val data: PresenceData? = null,
    )

    @Serializable
    private data class PresenceData(
        val joins: Map<String, JsonObject> = emptyMap(),
        val leaves: Map<String, JsonObject> = emptyMap(),
    )

    companion object {
        private val client by lazy {
            createApiHttpClient().config {
                followRedirects = false
                install(WebSockets) {
                    pingIntervalMillis = 15_000
                    maxFrameSize = 1024L * 1024L
                }
            }
        }

        internal fun socketUrl(server: ServerConfiguration, partyId: String, memberId: String): String {
            require(server.isNuvioApi)
            val protocol = if (server.isSecure) "wss" else "ws"
            val base = server.backendUrl.substringAfter("://")
            return "$protocol://$base/v1/party/${partyId.encodeURLPathPart()}/ws?member_id=${memberId.encodeURLParameter()}"
        }

        internal fun outgoing(event: String?, payload: JsonObject) = buildJsonObject {
            put("type", if (event == null) "track" else "broadcast")
            if (event != null) put("event", event)
            put("payload", payload)
        }
    }
}
