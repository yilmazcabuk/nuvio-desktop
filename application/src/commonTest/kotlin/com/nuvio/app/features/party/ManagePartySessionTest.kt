package com.nuvio.app.features.party

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ManagePartySessionTest {
    @Test
    fun checksAvailabilityAndIdentityBeforeStartingAndNormalizesCodes() = runTest {
        val remote = PartySessionFixture()
        remote.serverSupportsParty.value = false
        val session = remote.session(backgroundScope)
        runCurrent()
        assertEquals(PartyError.Unavailable, session.join("abc 234"))
        remote.serverSupportsParty.value = true
        remote.signInChanges.value = false
        runCurrent()
        assertEquals(PartyError.SignInRequired, session.join("abc 234"))
        assertTrue(remote.codes.isEmpty())
        remote.signInChanges.value = true
        runCurrent()
        assertEquals(remote.media, session.preview("abc-234").media)
        assertNull(session.join("abc 234"))
        runCurrent()
        assertEquals(listOf("ABC234", "ABC234"), remote.codes)
        assertEquals(1, remote.companionStops)
        assertEquals("host", remote.chat?.memberId)
        assertEquals(1000L, session.nowMs())
        assertFalse(session.state.value.busy)
        remote.signInChanges.value = false
        runCurrent()
        assertNull(session.state.value.party)
        assertNull(remote.chat)
        assertEquals(1, remote.closed)
        assertEquals(0, remote.leaves)
    }

    @Test
    fun connectionRestoresStateAndCoalescesPresenceAndPlaybackWrites() = runTest {
        val remote = PartySessionFixture()
        val session = remote.session(backgroundScope)
        assertNull(session.create(remote.media))
        runCurrent()
        remote.connect(true)
        runCurrent()
        assertEquals(1, remote.requests)
        assertEquals(1, remote.refreshes)
        assertEquals(PartyPresence("host"), remote.tracks.single())
        assertEquals(remote.tracks, remote.status)
        session.setLocalStatus(PartyMemberStatus.Loading, remote.media.key)
        session.setLocalStatus(PartyMemberStatus.Ready, remote.media.key)
        session.publishPlayback(false, 20, 1f)
        session.publishPlayback(true, 40, 1f)
        runCurrent()
        assertEquals(listOf(1L, 2L), remote.broadcasts.map { it.seq })
        advanceTimeBy(249)
        assertEquals(1, remote.status.size)
        advanceTimeBy(2)
        assertEquals(PartyMemberStatus.Ready, remote.status.last().status)
        assertEquals(2, remote.status.size)
        advanceTimeBy(1249)
        assertTrue(remote.persisted.isEmpty())
        runCurrent()
        assertEquals(40L, remote.persisted.single().second?.positionMs)
        remote.connect(false)
        runCurrent()
        assertFalse(requireNotNull(session.state.value.party).connected)
        remote.connect(true)
        runCurrent()
        assertEquals(2, remote.requests)
        assertEquals(3, remote.broadcasts.size)
        assertEquals(2L, remote.broadcasts.last().seq)
    }

    @Test
    fun guestOnlyAcceptsHostStreamsAndClearsPlaybackOnMediaChange() = runTest {
        val remote = PartySessionFixture()
        remote.snapshot = remote.snapshot.copy(memberId = "guest", party = remote.info.copy(hostOnly = true))
        val session = remote.session(backgroundScope)
        assertNull(session.join("ABC234"))
        runCurrent()
        val stream = PartyStream(remote.media.key, "https://cdn.example/video")
        session.publishPlayback(true, 10, 1f)
        remote.message(PartySignal.Stream("guest", stream))
        remote.message(PartySignal.State(PartyPlayback(1, "guest", false, 80, at = 10)))
        runCurrent()
        assertNull(session.sharedStream.value)
        assertNull(session.playback.value)
        assertTrue(remote.broadcasts.isEmpty())
        remote.message(PartySignal.Stream("host", stream.copy(url = "http://localhost:8080/video")))
        runCurrent()
        assertNull(session.sharedStream.value)
        remote.message(PartySignal.Stream("host", stream))
        remote.message(PartySignal.State(PartyPlayback(2, "host", true, 20, at = 15)))
        runCurrent()
        assertEquals(stream, session.sharedStream.value)
        assertEquals(20L, session.playback.value?.positionMs)
        remote.message(PartySignal.Media(remote.media.copy(metaId = "tt2"), null))
        runCurrent()
        assertNull(session.sharedStream.value)
        assertNull(session.playback.value)
    }

    @Test
    fun lostSeatRejoinsButExplicitRemovalEndsTheSession() = runTest {
        val remote = PartySessionFixture()
        val session = remote.session(backgroundScope)
        assertNull(session.create(remote.media))
        runCurrent()
        session.publishPlayback(true, 200, 1f)
        remote.snapshot = remote.snapshot.copy(memberId = "new")
        remote.message(PartySignal.MemberLeft("host", false, null))
        runCurrent()
        assertEquals(listOf("ABC234"), remote.codes)
        assertEquals("new", session.state.value.party?.memberId)
        assertEquals("new", remote.chat?.memberId)
        assertEquals(200L, session.playback.value?.positionMs)
        remote.message(PartySignal.MemberLeft("new", true, null))
        runCurrent()
        assertNull(session.state.value.party)
        assertNull(session.playback.value)
        assertNull(remote.chat)
        assertEquals(2, remote.closed)
        advanceTimeBy(121_000)
        assertEquals(0, remote.heartbeatCount)
        assertTrue(remote.persisted.isEmpty())
    }

    @Test
    fun failedHostChangeRollsBackAndDisablingOnForegroundStopsTheSession() = runTest {
        val remote = PartySessionFixture()
        val session = remote.session(backgroundScope)
        assertNull(session.create(remote.media))
        runCurrent()
        remote.snapshot = PartySnapshot(error = "unavailable")
        session.setHostOnly(true)
        runCurrent()
        assertFalse(requireNotNull(session.state.value.party).hostOnly)
        remote.enabled = false
        remote.foregroundEvents.emit(Unit)
        runCurrent()
        assertFalse(session.available.value)
        assertNull(session.state.value.party)
        remote.enabled = true
        remote.foregroundEvents.emit(Unit)
        runCurrent()
        assertTrue(session.available.value)
    }
}
