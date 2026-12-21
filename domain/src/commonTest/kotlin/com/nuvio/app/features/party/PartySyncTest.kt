package com.nuvio.app.features.party

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PartySyncTest {
    @Test
    fun hostCoordinatesWhenOnline() {
        val party = party(memberId = "b", hostMemberId = "a", online = listOf("a", "b"))
        assertEquals("a", PartySync.coordinatorId(party))
    }

    @Test
    fun oldestOnlineMemberCoordinatesWhenHostIsAway() {
        val party = party(memberId = "c", hostMemberId = "a", online = listOf("b", "c"))
        assertEquals("b", PartySync.coordinatorId(party))
    }

    @Test
    fun hostOnlyKeepsCoordinationWithHostWhenHostIsAway() {
        val party = party(memberId = "c", hostMemberId = "a", online = listOf("b", "c")).copy(hostOnly = true)
        assertEquals("a", PartySync.coordinatorId(party))
    }

    @Test
    fun onlyHostControlsInHostOnlyParty() {
        val party = party(memberId = "b", hostMemberId = "a", online = listOf("a", "b"))
        assertTrue(party.canControl)
        assertFalse(party.copy(hostOnly = true).canControl)
        assertTrue(party.copy(hostOnly = true, memberId = "a").canControl)
    }

    @Test
    fun waitingIgnoresOtherTitlesAndSkippedMembers() {
        val media = PartyMedia(type = "movie", metaId = "tt1", metaType = "movie")
        val party = party(memberId = "a", hostMemberId = "a", online = emptyList()).copy(
            media = media,
            presence = mapOf(
                "a" to PartyPresence("a", PartyMemberStatus.Ready, media.key),
                "b" to PartyPresence("b", PartyMemberStatus.Buffering, media.key),
                "c" to PartyPresence("c", PartyMemberStatus.Loading, "movie|tt2||"),
                "d" to PartyPresence("d", PartyMemberStatus.Loading, media.key),
            ),
        )
        assertEquals(listOf("b", "d"), PartySync.waitingMemberIds(party, ignored = emptySet()))
        assertEquals(listOf("b"), PartySync.waitingMemberIds(party, ignored = setOf("d")))
    }

    @Test
    fun mediaKeyIgnoresSourceDetails() {
        val first = PartyMedia(type = "series", metaId = "tt9", metaType = "series", season = 1, episode = 2, source = PartySource(infoHash = "x"))
        val second = first.copy(source = PartySource(infoHash = "y"), title = "Other")
        assertEquals(first.key, second.key)
        assertFalse(first.key == first.copy(episode = 3).key)
    }

    @Test
    fun membersBehindNeverHoldUpTheParty() {
        val media = PartyMedia(type = "movie", metaId = "tt1", metaType = "movie")
        val party = party(memberId = "a", hostMemberId = "a", online = emptyList()).copy(
            media = media,
            presence = mapOf(
                "b" to PartyPresence("b", PartyMemberStatus.Behind, media.key, behindMs = 30_000),
                "c" to PartyPresence("c", PartyMemberStatus.Buffering, media.key),
            ),
        )
        assertEquals(listOf("c"), PartySync.waitingMemberIds(party, ignored = emptySet()))
    }

    private fun party(memberId: String, hostMemberId: String, online: List<String>) = ActiveParty(
        id = "p",
        code = "ABC234",
        memberId = memberId,
        hostMemberId = hostMemberId,
        members = listOf("a", "b", "c").map { PartyMember(id = it, displayName = it.uppercase()) },
        presence = online.associateWith { PartyPresence(it, PartyMemberStatus.Ready) },
        media = PartyMedia(type = "movie", metaId = "tt1", metaType = "movie"),
        maxMembers = 3,
        connected = true,
    )

    @Test
    fun presenceDistinguishesOfflineWatchingAndBehindOnTheSameTitle() {
        val party = party("a", "a", emptyList())
        val member = requireNotNull(party.member("b"))
        assertEquals(PartyPresenceState.Offline, party.presenceState(member))
        assertEquals(PartyMemberStatus.Browsing, party.presenceOf(requireNotNull(party.member("a")))?.status)
        val ready = PartyPresence("b", PartyMemberStatus.Ready, party.mediaKey)
        fun withPresence(status: PartyPresence) = party.copy(presence = mapOf("b" to status))
        assertEquals(PartyPresenceState.Watching, withPresence(ready).presenceState(member))
        assertEquals(PartyPresenceState.Busy, withPresence(ready.copy(status = PartyMemberStatus.Buffering)).presenceState(member))
        val behind = ready.copy(status = PartyMemberStatus.Behind, behindMs = 1000L)
        assertEquals(PartyPresenceState.Away, withPresence(behind).presenceState(member))
        assertEquals(1000L, withPresence(behind).behindMs(member))
        assertEquals(null, withPresence(behind.copy(mediaKey = "other")).behindMs(member))
    }
}
