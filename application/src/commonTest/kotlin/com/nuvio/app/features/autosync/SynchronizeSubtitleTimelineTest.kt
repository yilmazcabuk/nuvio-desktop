package com.nuvio.app.features.autosync

import com.nuvio.app.features.audiosync.AudioSyncLock
import com.nuvio.app.features.player.SubtitleSyncCue
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

@OptIn(ExperimentalCoroutinesApi::class)
class SynchronizeSubtitleTimelineTest {
    private object TestLock : AudioSyncLock {
        override fun <T> withLock(action: () -> T) = action()
    }

    private class Sources(
        override val cpuDispatcher: CoroutineDispatcher,
        val fetch: suspend () -> SubtitleDownload,
    ) : SubtitleSyncSources {
        override val aggressiveMode = false
        override fun newLock() = TestLock
        override fun elapsedMs() = 0L
        override suspend fun load(sourceUrl: String, sourceHeaders: Map<String, String>) = null
        override fun candidateTracks(sourceKey: String, preferredLanguage: String?) = emptyList<ReferenceTrack>()
        override suspend fun download(
            url: String,
            headers: Map<String, String>,
            maxResponseBodyBytes: Int,
            languageHint: String?,
        ) = fetch()
    }

    @Test
    fun rateLimitRetriesOnceAfterTheDelay() = runTest {
        var requests = 0
        val sources = Sources(StandardTestDispatcher(testScheduler)) {
            if (++requests == 1) SubtitleDownload(429, "") else SubtitleDownload(200, "captions")
        }
        assertEquals("captions", SynchronizeSubtitleTimeline(sources).downloadSubtitleBody("sub", emptyMap()))
        assertEquals(2, requests)
        assertEquals(900L, currentTime)
    }

    @Test
    fun requestTimeoutCancelsTheUnderlyingFetch() = runTest {
        var cancelled = false
        val sources = Sources(StandardTestDispatcher(testScheduler)) {
            try { awaitCancellation() } finally { cancelled = true }
        }
        assertFailsWith<IllegalStateException> {
            SynchronizeSubtitleTimeline(sources).downloadSubtitleBody("sub", emptyMap())
        }
        assertEquals(true, cancelled)
        assertEquals(15_000L, currentTime)
    }

    @Test
    fun duplicateSeeksKeepLiveCaptionsInTheSameGeneration() {
        val store = LiveSubtitleTracks(TestLock) { 0L }
        store.reset("source")
        store.beginNewGeneration("source", 10_000L)
        repeat(3) { index ->
            store.record("source", "track", "en", null, 0, 0, SubtitleSyncCue(index * 1_000L, text = "cue"))
        }
        store.beginNewGeneration("source", 10_500L)
        store.record("source", "track", "en", null, 0, 0, SubtitleSyncCue(3_000L, text = "cue"))
        assertEquals(4, store.candidateTracks("source", "en").single().cues.size)
        store.reset("source")
        assertEquals(emptyList(), store.candidateTracks("source", "en"))
    }
}
