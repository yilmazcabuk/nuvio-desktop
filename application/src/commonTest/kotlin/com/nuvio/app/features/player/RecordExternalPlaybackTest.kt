package com.nuvio.app.features.player

import com.nuvio.app.features.tracking.TrackingScrobbleAction
import com.nuvio.app.features.watchprogress.WatchProgressPlaybackSession
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RecordExternalPlaybackTest {
    @Test
    fun completionWithoutPositionScrobblesFullDurationAndSeekSkipsAddons() = runTest {
        val session = WatchProgressPlaybackSession(1, "movie", "tt1234567", "movie", "tt1234567", "Title")
        val events = mutableListOf<String>()
        val playback = RecordExternalPlayback(
            activeProfileId = { 1 },
            save = { _, snapshot -> events.add("saved ${snapshot.isEnded}") },
            notifyAddon = { _, _, position, _ -> events.add("addon $position") },
            scrobble = { _, _, event -> events.add("stop ${event.progressPercent}") },
            scrobbleSeek = { _, _, event -> events.add("seek ${event.progressPercent}") },
        )
        assertNull(ExternalPlaybackResult(0, null, true).progressSnapshot())
        playback.recordExternalPlaybackProgress(ExternalPlaybackResult(0, 600_000, false), session)
        playback.sendExternalPlaybackEvent(session, TrackingScrobbleAction.START, 150_000, 600_000, seek = true)
        playback.sendExternalPlaybackEvent(session.copy(profileId = 2), TrackingScrobbleAction.START, 1, 600_000)
        assertEquals(listOf("saved true", "addon 600000", "stop 100.0", "seek 25.0"), events)
    }
}
