package com.nuvio.app.features.party

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

class CoordinatePartyPlaybackTest {
    private val party = object : PartyRoom {
        override val memberId = "host"
        override val hostMemberId = "host"
        override val hostOnly = false
        override val mediaKey = "movie"
        override val connected = true
        override val members = emptyList<PartyParticipant>()
        override val presence = mapOf("guest" to object : MemberPresence {
            override val memberId = "guest"
            override val mediaKey = "movie"
            override val isWaiting = true
        })
    }

    @Test
    fun resumedPartyWaitsAfterGraceThenSkipsTheTimedOutGuest() = runTest {
        val time = TestTimeSource()
        val actions = mutableListOf<Boolean>()
        val coordinator = CoordinatePartyPlayback(PartyClock(time) { 1000L }) { paused, _, _, waiting ->
            assertEquals(paused, waiting)
            actions += paused
        }
        val playing = PartyPlayback(1, paused = false, positionMs = 0, at = 0)
        coordinator.resumed(party, wasWaiting = false)
        coordinator.tick(party, playing)
        time += 4.seconds
        coordinator.tick(party, playing.copy(mediaKey = "another"))
        coordinator.tick(party, playing)
        val waiting = playing.copy(paused = true, waiting = true)
        time += 15.seconds
        coordinator.tick(party, waiting)
        assertEquals(listOf(true), actions)
        time += 1.seconds
        coordinator.tick(party, waiting)
        coordinator.tick(party, playing)
        assertEquals(listOf(true, false), actions)
        coordinator.stopIgnoring("guest")
        coordinator.tick(party, playing)
        assertEquals(listOf(true, false, true), actions)
    }
}
