package com.nuvio.app.features.party

import com.nuvio.app.features.streams.StreamBadge
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PartyPayloadsTest {
    private val stream = PartyStream(
        mediaKey = "movie|tt1||",
        url = "https://cdn.example.com/movie.mkv",
        headers = mapOf("Referer" to "https://example.com"),
        responseHeaders = mapOf("Content-Type" to "video/x-matroska"),
        name = "TB HD",
        description = "Movie 2017\n1.5 GB",
        addonName = "Torrentio",
        addonId = "addon:torrentio",
        addonLogo = "https://example.com/logo.png",
        filename = "movie.mkv",
        videoSize = 1_500_000_000L,
        bingeGroup = "torrentio|720p",
        badges = listOf(StreamBadge(name = "HDR", imageURL = "https://example.com/hdr.png")),
    )

    @Test
    fun guestsGetTheHostClearKeys() {
        val keys = "00112233445566778899aabbccddeeff:ffeeddccbbaa99887766554433221100"
        val payload = partyJson.encodeToString(PartyStreamPayload.serializer(), stream.copy(clearKeys = keys).toPayload())
        assertTrue(payload.contains("\"clear_keys\""))
        val decoded = partyJson.decodeFromString(PartyStreamPayload.serializer(), payload).toStream()
        assertEquals(keys, decoded.toStreamItem().behaviorHints.clearKeys)
    }

    @Test
    fun sharedStreamSurvivesTheWire() {
        val encoded = partyJson.encodeToString(PartyStreamPayload.serializer(), stream.toPayload())
        assertEquals(stream, partyJson.decodeFromString(PartyStreamPayload.serializer(), encoded).toStream())
    }

    @Test
    fun behindPresenceSurvivesTheWire() {
        val presence = PartyPresence("b", PartyMemberStatus.Behind, "movie|tt1||", behindMs = 15_000)
        val encoded = partyJson.encodeToString(PartyPresencePayload.serializer(), presence.toPayload())
        assertEquals(presence, partyJson.decodeFromString(PartyPresencePayload.serializer(), encoded).toPresence())
    }

    @Test
    fun previewsReadTheServerReply() {
        val preview = partyJson.decodeFromString(
            PartyPreviewPayload.serializer(),
            """{"host":{"id":"h","avatar_url":null,"avatar_color":"#48B461","display_name":"Aju"},""" +
                """"media":{"type":"series","title":"Ted Lasso","season":1,"episode":6,"description":"Richmond plays Everton.",""" +
                """"meta_id":"tt10986410","video_id":"tt10986410:1:6","meta_type":"series"},""" +
                """"members":1,"max_members":3}""",
        ).toPreview()
        assertEquals("Ted Lasso", preview.media?.title)
        assertEquals(6, preview.media?.episode)
        assertEquals("Richmond plays Everton.", preview.media?.description)
        assertEquals(null, preview.media?.source)
        assertEquals(PartyMember(id = "h", displayName = "Aju", avatarColor = "#48B461"), preview.host)
        assertFalse(preview.isFull)
        assertTrue(preview.copy(members = 3).isFull)

        val missing = partyJson.decodeFromString(PartyPreviewPayload.serializer(), """{"error":"party_not_found"}""").toPreview()
        assertEquals(PartyError.NotFound, partyErrorOf(missing.error))
        assertEquals(null, missing.media)
    }

    @Test
    fun nestedRoomAndPlaybackFieldsUseServerNames() {
        val body = """
            {
                "party": {
                    "id": "r", "code": "ABC234", "host_member_id": "h", "host_only": true,
                    "media": {
                        "type": "series", "meta_id": "tt1", "meta_type": "series", "season": 3, "episode": 4,
                        "source": {"info_hash": "abc", "file_idx": 2, "video_size": 123}
                    },
                    "playback": {
                        "seq": 9, "member_id": "h", "paused": true, "position_ms": 100, "at": 50,
                        "media_key": "series|tt1|3|4", "waiting": true
                    }
                },
                "members": [{"id": "h", "display_name": "Alice"}],
                "member_id": "h", "server_time_ms": 55, "unknown": false
            }
        """
        val snapshot = partyJson.decodeFromString(PartySnapshotPayload.serializer(), body).toSnapshot()
        val active = requireNotNull(snapshot.toActiveParty())
        assertTrue(active.isHost && active.hostOnly)
        assertEquals(3, active.maxMembers)
        assertEquals("Alice", active.member("h")?.displayName)
        assertEquals(PartySource(infoHash = "abc", fileIdx = 2, videoSize = 123), active.media.source)
        assertEquals(PartyPlayback(9, "h", true, 100, 1f, 50, active.mediaKey, true), snapshot.party?.playback)
        assertEquals(55L, snapshot.serverTimeMs)
        val encoded = partyJson.encodeToString(PartyMediaPayload.serializer(), active.media.toPayload())
        assertTrue("\"file_idx\":2" in encoded)
        assertEquals(active.media, partyJson.decodeFromString(PartyMediaPayload.serializer(), encoded).toMedia())
    }

    @Test
    fun allPresenceStatusesKeepTheirWireNames() {
        for (status in PartyMemberStatus.entries) {
            val presence = PartyPresence("me", status)
            val encoded = partyJson.encodeToString(PartyPresencePayload.serializer(), presence.toPayload())
            assertTrue("\"status\":\"" + status.name.lowercase() + "\"" in encoded)
            assertEquals(presence, partyJson.decodeFromString(PartyPresencePayload.serializer(), encoded).toPresence())
        }
    }
}
