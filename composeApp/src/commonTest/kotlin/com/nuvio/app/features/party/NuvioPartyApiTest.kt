package com.nuvio.app.features.party

import com.nuvio.app.core.network.NuvioApiException
import com.nuvio.app.core.network.ServerCapabilities
import com.nuvio.app.core.network.ServerConfiguration
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NuvioPartyApiTest {
    private val server = ServerConfiguration(
        backendUrl = "http://localhost:8080",
        publishableKey = "",
        capabilities = ServerCapabilities(emailPasswordAuth = true, tvLogin = true, watchParty = true),
        isCustom = true,
        discoveryVersion = 2,
        apiVersion = "v1",
    )

    @Test
    fun clockAvailabilityAndPreviewDoNotRequireLogin() = runTest {
        val api = NuvioPartyApi { method, path, body, authenticated ->
            assertFalse(authenticated)
            assertEquals("GET", method)
            assertNull(body)
            when (path) {
                "/v1/party/enabled" -> "true"
                "/v1/party/clock" -> "1712345678910"
                "/v1/party/preview/ABCDEF" -> """{"members":2,"max_members":3,"host":null,"media":null}"""
                else -> error(path)
            }
        }
        assertTrue(api.enabled())
        assertEquals(1712345678910L, api.clock())
        assertEquals(2, api.preview("ABCDEF").members)
    }

    @Test
    fun createAndJoinNestIdentityAndDecodeNativeSnapshots() = runTest {
        val identity = PartyIdentity("device", "Alice", null, "#888888", 3)
        val api = NuvioPartyApi { method, path, body, authenticated ->
            assertTrue(authenticated)
            assertEquals("POST", method)
            val payload = requireNotNull(body)
            val user = payload.getValue("identity").jsonObject
            assertEquals("device", user.getValue("device_id").jsonPrimitive.content)
            assertEquals("3", user.getValue("profile_index").jsonPrimitive.content)
            when (path) {
                "/v1/party" -> assertEquals("film", payload.getValue("media").jsonObject.getValue("meta_id").jsonPrimitive.content)
                "/v1/party/join" -> assertEquals("ABCDEF", payload.getValue("code").jsonPrimitive.content)
                else -> error(path)
            }
            """{"member_id":"me","server_time_ms":42,"members":[],"error":null,"party":null}"""
        }
        assertEquals("me", api.create(identity, PartyMedia("movie", "film", "movie"), null).memberId)
        assertEquals(42L, api.join("ABCDEF", identity).serverTimeMs)
    }

    @Test
    fun snapshotPlaybackRoundTripsThroughCreateAndUpdate() = runTest {
        val identity = PartyIdentity("device", "Alice", null, null, 1)
        val wirePlayback = buildJsonObject {
            put("seq", 17)
            put("member_id", "host")
            put("paused", true)
            put("position_ms", 42_500L)
            put("rate", 1.25f)
            put("at", 1_712_345_678_910L)
            put("media_key", "series|tt9|2|3")
            put("waiting", true)
        }
        val snapshot = """
            {"party":{
                "id":"room","code":"ABCDEF",
                "media":{"type":"series","meta_type":"series","meta_id":"tt9","season":2,"episode":3},
                "playback":$wirePlayback
            }}
        """.trimIndent()
        val writes = mutableListOf<JsonObject>()
        val api = NuvioPartyApi { method, path, body, authenticated ->
            assertTrue(authenticated)
            when ("$method $path") {
                "POST /v1/party/join" -> snapshot
                "POST /v1/party", "PUT /v1/party/room" -> {
                    writes += requireNotNull(body).getValue("playback").jsonObject
                    "{}"
                }
                else -> error("Unexpected party request $method $path")
            }
        }

        val room = requireNotNull(api.join("ABCDEF", identity).party)
        val playback = requireNotNull(room.playback)
        assertEquals(
            PartyPlayback(
                seq = 17,
                memberId = "host",
                paused = true,
                positionMs = 42_500L,
                rate = 1.25f,
                at = 1_712_345_678_910L,
                mediaKey = room.media.key,
                waiting = true,
            ),
            playback,
        )
        api.create(identity, room.media, playback)
        api.update(room.id, identity.deviceId, null, playback)
        assertEquals(listOf(wirePlayback, wirePlayback), writes)
    }

    @Test
    fun authenticatedRoutesKeepTheDeviceAndRoomSeparate() = runTest {
        val requests = mutableListOf<String>()
        val api = NuvioPartyApi { method, path, body, authenticated ->
            assertTrue(authenticated)
            if (method == "GET") {
                assertNull(body)
            } else {
                assertEquals("d&x", requireNotNull(body).getValue("device_id").jsonPrimitive.content)
                assertFalse("party_id" in body)
            }
            requests += "$method $path"
            if (path.endsWith("heartbeat")) throw NuvioApiException(403, "not a party device")
            "{}"
        }
        api.linkProfile("d&x", 1, "me")
        assertEquals("not_member", api.heartbeat("room", "d&x").error)
        api.update("room", "d&x", null, PartyPlayback(1, "me", true, 25L, at = 100))
        api.setHostOnly("room", "d&x", true)
        api.removeMember("room", "d&x", "other")
        api.sendMessage("room", "d&x", "hello", "client")
        api.listMessages("room", "d&x", 10L)
        api.leave("room", "d&x")
        api.end("room", "d&x")
        assertEquals(
            listOf(
                "POST /v1/party/link-profile",
                "POST /v1/party/room/heartbeat",
                "PUT /v1/party/room",
                "PUT /v1/party/room/host-only",
                "POST /v1/party/room/members/remove",
                "POST /v1/party/room/messages",
                "GET /v1/party/room/messages?device_id=d%26x&after=10",
                "POST /v1/party/room/leave",
                "POST /v1/party/room/end",
            ),
            requests,
        )
    }

    @Test
    fun socketUsesNativePathAndRoutesBroadcastAndPresenceFrames() {
        assertEquals("ws://localhost:8080/v1/party/room/ws?member_id=me", NuvioPartySocket.socketUrl(server, "room", "me"))
        assertEquals(
            "wss://example.com/sub/v1/party/room/ws?member_id=me",
            NuvioPartySocket.socketUrl(server.copy(backendUrl = "https://example.com/sub"), "room", "me"),
        )
        val socket = NuvioPartySocket(server, "room", "me", PartyChannel.COMPANION_EVENTS)
        val messages = mutableListOf<Pair<String, JsonObject>>()
        val receive = { event: String, data: JsonObject -> messages += event to data }
        val payload = buildJsonObject { put("member_id", "other") }
        socket.receive(NuvioPartySocket.outgoing("chat", payload).toString(), receive, null)
        socket.receive(NuvioPartySocket.outgoing("state", payload).toString(), receive, null)
        socket.receive("not json", receive, null)
        assertEquals(listOf("chat" to payload), messages)
        val track = NuvioPartySocket.outgoing(null, payload)
        assertEquals("track", track.getValue("type").jsonPrimitive.content)
        assertEquals(payload, track.getValue("payload"))
        assertFalse("event" in track)
        var members = emptyMap<String, JsonObject>()
        socket.receive("""{"type":"presence","data":{"joins":{"other":$payload},"leaves":{}}}""", receive) { joins, leaves ->
            assertTrue(leaves.isEmpty())
            members = joins
        }
        assertEquals(mapOf("other" to payload), members)
    }
}
