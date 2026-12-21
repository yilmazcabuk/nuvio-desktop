package com.nuvio.app.features.party

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PartySignalCodecTest {
    private fun json(value: String): JsonObject = partyJson.parseToJsonElement(value).jsonObject

    @Test
    fun roundTripsPlaybackPresenceAndStreamRemoval() {
        val playback = PartyPlayback(9, "host", true, 23, 1.5f, 12, "title", waiting = true)
        assertEquals(PartySignal.State(playback), playback.encodePlayback().partySignal("state"))
        val status = PartyPresence("guest", PartyMemberStatus.Behind, "title", 123)
        assertEquals(PartySignal.Status(status), status.encodePresence().partySignal("status"))
        val stream = PartyStream("title", "https://cdn.example/file")
        assertEquals(PartySignal.Stream("host", stream), encodeSharedStream("host", stream).partySignal("stream"))
        assertEquals(PartySignal.Stream("host", null), encodeSharedStream("host", null).partySignal("stream"))
        assertEquals(json("""{"member_id":"host","stream":null}"""), encodeSharedStream("host", null))
    }

    @Test
    fun readsControlMembershipAndTerminationReasons() {
        assertEquals(PartySignal.Control(true), json("""{"host_only":true}""").partySignal("control"))
        assertEquals(PartySignal.StateRequest("m"), json("""{"member_id":"m"}""").partySignal("state_request"))
        assertEquals(PartySignal.MemberJoined("m"), json("""{"member_id":"m"}""").partySignal("member_joined"))
        val left = json("""{"member_id":"m","reason":"removed","host_member_id":"n"}""")
        assertEquals(PartySignal.MemberLeft("m", removed = true, "n"), left.partySignal("member_left"))
        assertEquals(PartySignal.Ended(disabled = true), json("""{"reason":"disabled"}""").partySignal("ended"))
    }

    @Test
    fun readsChatAndMediaWithoutRequiringOptionalFields() {
        val payload = json("""{"id":5,"member_id":"a","client_id":"k","body":"Hello","sent_at":12}""")
        val message = PartyChatMessage("id:5", 5, "a", "", null, null, "Hello", 12, false, "k")
        assertEquals(PartySignal.Chat(message), payload.partySignal("chat"))
        val media = json("""{"media":{"type":"movie","meta_type":"movie","meta_id":"tt1"},"playback":null}""")
        assertEquals(PartySignal.Media(PartyMedia("movie", "tt1", "movie"), null), media.partySignal("media"))
    }

    @Test
    fun ignoresUnknownAndMalformedEvents() {
        val empty = json("{}")
        for (event in listOf("unknown", "state", "status", "control", "media", "chat")) {
            assertNull(empty.partySignal(event))
        }
        assertNull(json("""{"member_id":"me","status":"unknown"}""").partyPresence())
    }
}
