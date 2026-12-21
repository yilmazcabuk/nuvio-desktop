package com.nuvio.app.features.party

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PartySessionRulesTest {
    private val media = PartyMedia("movie", "tt1", "movie")
    private val party = ActiveParty(
        "id", "ABC234", "guest", "host", listOf(PartyMember("guest", "Guest")),
        emptyMap(), media, 3, connected = true, hostOnly = true,
    )

    @Test
    fun identityTrimsAndLimitsNamesAndRestrictsAvatars() {
        fun identity(name: String?, url: String?, color: String?, root: String? = null) =
            partyIdentity("device", name, url, color, 2, root)

        val fallback = identity("  ", "http://other/private", "#999")
        assertEquals(PartyIdentity("device", "Nuvio", null, null, 2), fallback)
        val custom = identity("  " + "a".repeat(45), "http://host/img/3", "#aAbB00", "http://host/img/")
        assertEquals("a".repeat(40), custom.displayName)
        assertEquals("http://host/img/3", custom.avatarUrl)
        assertEquals("#aAbB00", custom.avatarColor)
        assertNull(identity(null, "https://" + "a".repeat(512), null).avatarUrl)
        assertEquals("https://image", identity(null, "https://image", null).avatarUrl)
        assertEquals("https://nuvio.tv/party/ABC234", partyInviteLink("ABC234", customServer = false))
        assertEquals("nuvio://party/ABC234", partyInviteLink("ABC234", customServer = true))
    }

    @Test
    fun playbackKeepsSequencingBoundsHostAndTitleRestrictions() {
        val first = party.nextPlayback(null, false, -20L, 0f, false, media.key, 10L)
        val next = party.nextPlayback(first, true, 30L, 5f, true, media.key, 11L)
        assertEquals(PartyPlayback(1, "guest", false, 0L, .25f, 10L, media.key), first)
        assertEquals(PartyPlayback(2, "guest", true, 30L, 4f, 11L, media.key, true), next)
        assertFalse(party.acceptsPlayback(next, first))
        val host = next.copy(memberId = "host")
        assertFalse(party.acceptsPlayback(host.copy(mediaKey = "different"), first))
        assertTrue(party.acceptsPlayback(host.copy(mediaKey = null), first))
        assertFalse(party.acceptsPlayback(host, host))
        assertTrue(party.copy(hostOnly = false).acceptsPlayback(next, first))
    }

    @Test
    fun presenceUpdatesUseChannelKeysAndLeaveExistingStatusesUntouched() {
        val old = PartyPresence("old", PartyMemberStatus.Browsing)
        val active = party.copy(presence = mapOf("old" to old, "gone" to PartyPresence("gone")))
        val ready = PartyPresence("spoof", PartyMemberStatus.Ready, media.key)
        val delta = active.updatePresence(
            mapOf("host" to ready, "unknown" to null, "old" to ready, "guest" to ready),
            setOf("host", "guest", "gone"),
        )
        assertTrue(delta.membersLeft)
        assertEquals(setOf("host"), delta.ready)
        assertEquals(mapOf("host" to ready.copy(memberId = "host"), "old" to old, "unknown" to PartyPresence("unknown")), delta.presence)
        assertFalse(active.updatePresence(emptyMap(), setOf("guest")).membersLeft)
    }
}
