package com.nuvio.app.features.audiosync

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class MonitorAudioSyncTest {
    @Test
    fun waitsUntilTheLatestModelHasActuallyBeenApplied() = runTest {
        val monitor = MonitorAudioSync()
        val events = mutableListOf<AudioSyncEvent>()
        val latest = model(400.0)
        var current: SubtitleSyncModel? = model(300.0)
        monitor.report(AudioSyncStatus.Synced(300L, false))
        suspend fun poll() = monitor.poll(
            currentModel = { current },
            apply = { if (it != null) current = latest },
            isCurrent = { true },
            isConfirmed = { true },
            isPlaying = { true },
            notify = { events += it },
        )
        poll()
        assertEquals(emptyList(), events)
        poll()
        current = null
        monitor.report(AudioSyncStatus.Withdrawn)
        poll()
        assertEquals(listOf(AudioSyncEvent.Confirmed, AudioSyncEvent.Withdrawn), events)
    }

    @Test
    fun onlyPlayingTimeCountsAndAnUnmatchedRunReportsOnce() = runTest {
        val monitor = MonitorAudioSync()
        val events = mutableListOf<AudioSyncEvent>()
        suspend fun poll(playing: Boolean) = monitor.poll(
            currentModel = { null },
            apply = { error("no model") },
            isCurrent = { true },
            isConfirmed = { false },
            isPlaying = { playing },
            notify = { events += it },
        )
        repeat(1_200) { poll(false) }
        repeat(1_199) { poll(true) }
        assertEquals(emptyList(), events)
        repeat(10) { poll(true) }
        assertEquals(listOf<AudioSyncEvent>(AudioSyncEvent.Unmatched(300_000L)), events)
    }

    private fun model(shift: Double) = SubtitleSyncModel(listOf(SubtitleSyncSegment(0L, 1.0, shift)))
}
