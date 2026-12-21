package com.nuvio.app.features.party

import com.nuvio.app.features.player.PlayerPlaybackSnapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TestTimeSource

@OptIn(ExperimentalCoroutinesApi::class)
class FollowPartyPlaybackTest {
    private class Device(override val partyKey: String) : PartyPlaybackDevice {
        override var playbackSnapshot = PlayerPlaybackSnapshot(isPlaying = true, isLoading = false, durationMs = 100_000)
        override val hasController = true
        override val hasError = false
        override var partyAppInBackground = false
        override val keepsPlaybackInBackground = false
        override val initialLoadCompleted = true
        override var isScrubbingTimeline = false
        override var shouldPlay = true
        override var partyBehind = false
        override var partyBehindMs: Long? = null
        override var partyRateNudge: Float? = null
        var caughtUp = false
        val seeks = mutableListOf<Long>()
        val speeds = mutableListOf<Float>()

        override fun currentPlaybackPositionMs() = playbackSnapshot.positionMs
        override fun applyPartyPaused(paused: Boolean, force: Boolean) { shouldPlay = !paused }
        override fun clearPartyNudge(playback: PartyPlayback?) { partyRateNudge = null }
        override fun seekTo(positionMs: Long) { seeks += positionMs }
        override fun setPlaybackSpeed(rate: Float) { speeds += rate }
        override suspend fun showCaughtUp() { caughtUp = true }
    }

    @Test
    fun waitsForSeekToSettleBeforeNudgingAndStopsNudgingWhenAligned() = runTest {
        val fixture = PartySessionFixture()
        val session = fixture.session(backgroundScope)
        val device = Device(fixture.media.key)
        val time = TestTimeSource()
        val playback = PartyPlayback(1, "host", false, 5000L, at = 1000L)
        fixture.snapshot = fixture.snapshot.copy(memberId = "guest", party = fixture.info.copy(playback = playback))
        assertNull(session.join("ABC234"))
        backgroundScope.launch { FollowPartyPlayback(session, time).run(device) }
        advanceTimeBy(251)
        assertEquals(listOf(5000L), device.seeks)
        device.playbackSnapshot = device.playbackSnapshot.copy(positionMs = 4500L)
        time += 2500.milliseconds
        advanceTimeBy(250)
        assertTrue(device.speeds.isEmpty())
        time += 1.milliseconds
        advanceTimeBy(250)
        assertEquals(1.05f, device.partyRateNudge)
        device.playbackSnapshot = device.playbackSnapshot.copy(positionMs = 5000L)
        time += 500.milliseconds
        advanceTimeBy(250)
        assertNull(device.partyRateNudge)
    }

    @Test
    fun guestCatchingUpRejoinsAndRestoresPlayback() = runTest {
        val fixture = PartySessionFixture()
        val session = fixture.session(backgroundScope)
        val device = Device(fixture.media.key).apply { partyBehind = true }
        val playback = PartyPlayback(1, "host", false, 12_000L, at = 1000L)
        fixture.snapshot = fixture.snapshot.copy(memberId = "guest", party = fixture.info.copy(playback = playback, hostOnly = true))
        assertNull(session.join("ABC234"))
        backgroundScope.launch { FollowPartyPlayback(session, TestTimeSource()).run(device) }
        advanceTimeBy(251)
        assertEquals(12_000L, device.partyBehindMs)
        assertTrue(device.seeks.isEmpty())
        device.playbackSnapshot = device.playbackSnapshot.copy(positionMs = 11_000L)
        advanceTimeBy(250)
        assertTrue(device.caughtUp)
        assertFalse(device.partyBehind)
        assertNull(device.partyBehindMs)
        assertEquals(listOf(12_000L), device.seeks)
    }

    @Test
    fun publishesInitialHostStateOnceAndReportsOnlySustainedBuffering() = runTest {
        val fixture = PartySessionFixture()
        val session = fixture.session(backgroundScope)
        val device = Device(fixture.media.key)
        device.playbackSnapshot = device.playbackSnapshot.copy(isLoading = true)
        val time = TestTimeSource()
        assertNull(session.create(fixture.media))
        backgroundScope.launch { FollowPartyPlayback(session, time).run(device) }
        advanceTimeBy(251)
        assertEquals(PartyMemberStatus.Ready, session.state.value.party?.presence?.get("host")?.status)
        time += 1001.milliseconds
        advanceTimeBy(250)
        assertEquals(PartyMemberStatus.Buffering, session.state.value.party?.presence?.get("host")?.status)
        device.partyAppInBackground = true
        advanceTimeBy(250)
        assertEquals(PartyMemberStatus.Browsing, session.state.value.party?.presence?.get("host")?.status)
        assertEquals(1, fixture.broadcasts.size)
        session.leave()
        runCurrent()
        advanceTimeBy(500)
        assertNull(session.state.value.party)
    }
}
