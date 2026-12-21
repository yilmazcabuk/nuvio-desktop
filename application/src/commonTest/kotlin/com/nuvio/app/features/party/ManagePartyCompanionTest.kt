package com.nuvio.app.features.party

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ManagePartyCompanionTest {
    @Test
    fun linksOnceAndRevalidatesTheSameSeatAfterReconnect() = runTest {
        val remote = PartySessionFixture()
        val companion = remote.companion(backgroundScope)
        companion.start()
        companion.start()
        runCurrent()
        assertEquals(listOf<String?>(null), remote.linked)
        assertEquals("Alice", companion.state.value.link?.seat?.displayName)
        assertEquals("host", remote.chat?.memberId)
        remote.connect(false)
        runCurrent()
        assertFalse(requireNotNull(companion.state.value.link).reconnecting)
        remote.connect(true)
        runCurrent()
        assertEquals(listOf(null, "host"), remote.linked)
        assertEquals(1, remote.refreshes)
        remote.connect(false)
        runCurrent()
        assertTrue(requireNotNull(companion.state.value.link).reconnecting)
        remote.snapshot = PartySnapshot(error = "party_ended")
        remote.connect(true)
        runCurrent()
        assertEquals(PartyCompanionError.Ended, companion.state.value.error)
        assertNull(companion.state.value.link)
        assertNull(remote.chat)
        assertEquals(1, remote.closed)
        companion.leave()
        runCurrent()
        assertFalse(companion.state.value.active)
    }

    @Test
    fun companionRelaysChatAndMediaAndOnlyClosesWhenItsSeatLeaves() = runTest {
        val remote = PartySessionFixture()
        val companion = remote.companion(backgroundScope)
        companion.start()
        runCurrent()
        val next = remote.media.copy(metaId = "tt2")
        val message = PartyChatMessage("k", 1L, "guest", "Bob", null, null, "Hi", 120, false)
        remote.message(PartySignal.Chat(message))
        remote.message(PartySignal.Media(next, null))
        remote.message(PartySignal.MemberLeft("guest", false, "host"))
        runCurrent()
        assertEquals(listOf(message), remote.messages)
        assertEquals(next, companion.state.value.link?.media)
        remote.message(PartySignal.MemberLeft("host", false, null))
        runCurrent()
        assertEquals(PartyCompanionError.SeatLeft, companion.state.value.error)
        assertNull(remote.chat)
    }

    @Test
    fun activeRoomOrMissingProfilePreventsLinking() = runTest {
        val remote = PartySessionFixture()
        remote.companion(backgroundScope, requireNotNull(remote.snapshot.toActiveParty())).start()
        runCurrent()
        remote.profile = null
        remote.companion(backgroundScope).start()
        runCurrent()
        assertTrue(remote.linked.isEmpty())
    }
}
