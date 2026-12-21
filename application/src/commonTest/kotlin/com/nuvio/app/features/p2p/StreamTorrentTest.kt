package com.nuvio.app.features.p2p

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
class StreamTorrentTest {
    private val hash = "a".repeat(40)
    private val request = P2pStreamRequest(hash, 1)

    private inner class Engine : P2pEngine {
        var beforePrepared: suspend () -> Unit = {}
        var beforeDownload: suspend () -> Unit = {}
        var beforeReclaim: suspend () -> Unit = {}
        var magnets = 0
        var closed = false
        var sample = P2pAggregateStats(2, 1, 10, 4, 500, 200, 10, 5)
        var progress: P2pRouteStats? = P2pRouteStats(0.25f, 0.75f, 75L, 10L)
        val stopped = mutableListOf<String>()
        lateinit var events: P2pEngineEvents
        private var next = 0

        override suspend fun addMagnet(uri: String): String {
            magnets++
            return hash
        }

        override suspend fun prepare(torrentId: String, request: P2pStreamRequest): P2pRoute {
            beforePrepared()
            return P2pRoute("route-${++next}", "local", request.fileIdx ?: -1, 100L)
        }

        override suspend fun prepareDownload(torrentId: String, request: P2pStreamRequest): P2pDownloadStream {
            beforeDownload()
            return P2pDownloadStream("download", "local")
        }

        override suspend fun downloadStats(streamId: String) = P2pDownloadStreamStats(1, 2, 3L)
        override suspend fun stop(streamId: String) { stopped += streamId }
        override suspend fun reclaimCache() {
            beforeReclaim()
            sample = sample.copy(diskReclaimed = 95, diskUsed = 110)
        }
        override suspend fun close() { closed = true }
        override fun stats() = sample
        override suspend fun routeStats(route: P2pRoute) = progress
        override suspend fun observe(events: P2pEngineEvents) { this.events = events }
    }

    private fun TestScope.streams(engine: Engine, serial: Boolean = false) = StreamTorrent(
        backgroundScope,
        configuration = { P2pEngineConfiguration(true, P2pTorrentProfile.BALANCED, P2pCacheSize.GB_2) },
        createEngine = { engine },
        defaultTrackers = emptyList(),
        unknownError = { "fallback" },
        serializeStop = serial,
    )

    @Test fun latePrepareCannotPublishAfterStop() = runTest {
        val engine = Engine()
        val gate = CompletableDeferred<Unit>()
        engine.beforePrepared = { gate.await() }
        val playback = streams(engine)
        val pending = async { playback.startStream(request) }
        runCurrent()
        assertIs<P2pStreamingState.Connecting>(playback.state.value)
        playback.stopStream()
        assertEquals(P2pStreamingState.Idle, playback.state.value)
        gate.complete(Unit)
        assertFailsWith<CancellationException> { pending.await() }
        runCurrent()
        assertEquals(listOf("route-1"), engine.stopped)
        assertEquals(P2pStreamingState.Idle, playback.state.value)
    }

    @Test fun cancelledStartReleasesThePreparedRoute() = runTest {
        val engine = Engine()
        val gate = CompletableDeferred<Unit>()
        engine.beforePrepared = { withContext(NonCancellable) { gate.await() } }
        val playback = streams(engine)
        val pending = async { playback.startStream(request) }
        runCurrent()
        pending.cancel()
        gate.complete(Unit)
        pending.join()
        assertEquals(listOf("route-1"), engine.stopped)
        assertEquals(P2pStreamingState.Idle, playback.state.value)
    }

    @Test fun queuedStopCannotDetachReplacementOrPublishItsEvents() = runTest {
        val engine = Engine()
        val playback = streams(engine)
        playback.startStream(request)
        playback.stopStream()
        playback.startStream(request)
        runCurrent()
        engine.events.streamStopped(0, "route-1", "old")
        engine.events.torrentError(1, hash, "command")
        assertIs<P2pStreamingState.Streaming>(playback.state.value)
        assertEquals(listOf("route-1"), engine.stopped)
        assertEquals(1, engine.magnets)
        engine.events.streamStopped(0, "route-2", "")
        assertEquals(P2pStreamingState.Error("fallback"), playback.state.value)
        advanceTimeBy(1_500)
        assertEquals(P2pStreamingState.Error("fallback"), playback.state.value)
    }

    @Test fun statsTrackPayloadDeltaAndRetainLastRouteSample() = runTest {
        val engine = Engine()
        val playback = streams(engine)
        playback.startStream(request)
        runCurrent()
        engine.sample = engine.sample.copy(payloadDownloaded = 701L)
        engine.progress = null
        advanceTimeBy(251)
        val state = assertIs<P2pStreamingState.Streaming>(playback.state.value)
        assertEquals(201L, state.downloadedBytes)
        assertEquals(75L, state.verifiedBytes)
        assertEquals(0.25f, state.bufferProgress)
        engine.events.torrentError(0, hash, "problem")
        assertEquals(P2pStreamingState.Error("problem"), playback.state.value)
        playback.stopStream()
        runCurrent()
        assertEquals(listOf("route-1"), engine.stopped)
    }

    @Test fun downloadWaitsForPlaybackAndKeepsTheEngineOpen() = runTest {
        val engine = Engine()
        val playback = streams(engine)
        playback.startStream(request)
        assertFailsWith<IllegalStateException> { playback.clearCache() }
        engine.beforeDownload = { assertEquals(listOf("route-1"), engine.stopped) }
        val pending = async { playback.openDownloadStream(request) }
        runCurrent()
        assertFalse(pending.isCompleted)
        playback.stopStream()
        val download = pending.await()
        assertFailsWith<IllegalStateException> { playback.clearCache() }
        playback.shutdown()
        runCurrent()
        assertFalse(engine.closed)
        assertEquals(1, playback.downloadStreamStats(download.id)?.connectedPeers)
        assertEquals(1, engine.magnets)
        playback.closeDownloadStream(download.id)
        assertNull(playback.downloadStreamStats(download.id))
        assertTrue(engine.closed)
        assertEquals(listOf("route-1", "download"), engine.stopped)
    }

    @Test fun cancelledDownloadRegistrationDoesNotLeakAnEngine() = runTest {
        val engine = Engine()
        val gate = CompletableDeferred<Unit>()
        engine.beforeDownload = { withContext(NonCancellable) { gate.await() } }
        val playback = streams(engine)
        val pending = async { playback.openDownloadStream(request) }
        runCurrent()
        pending.cancel()
        gate.complete(Unit)
        pending.join()
        assertEquals(listOf("download"), engine.stopped)
        assertTrue(engine.closed)
    }

    @Test fun repeatedStopDoesNotLosePendingShutdown() = runTest {
        val engine = Engine()
        val playback = streams(engine)
        playback.startStream(request)
        playback.shutdown()
        playback.stopStream()
        runCurrent()
        assertTrue(engine.closed)
        assertEquals(listOf("route-1"), engine.stopped)
    }

    @Test fun configurationChangesReopenOnlyAfterTheLastDownloadCloses() = runTest {
        var config = P2pEngineConfiguration(true, P2pTorrentProfile.FAST, P2pCacheSize.GB_2)
        val engines = mutableListOf<Engine>()
        val playback = StreamTorrent(
            backgroundScope, { config }, { Engine().also(engines::add) }, emptyList(), { "fallback" },
        )
        playback.openDownloadStream(request)
        config = config.copy(uploadEnabled = false)
        playback.startStream(request)
        assertEquals(1, engines.size)
        playback.closeDownloadStream("download")
        assertFalse(engines.single().closed)
        playback.startStream(request)
        assertEquals(2, engines.size)
        assertTrue(engines.first().closed)
        assertEquals(1, engines.last().magnets)
    }

    @Test fun serialStopWaitsForTheCurrentNativeCommand() = runTest {
        val engine = Engine()
        val gate = CompletableDeferred<Unit>()
        engine.beforePrepared = { gate.await() }
        val playback = streams(engine, serial = true)
        val pending = async { playback.startStream(request) }
        runCurrent()
        playback.shutdown()
        runCurrent()
        assertIs<P2pStreamingState.Connecting>(playback.state.value)
        gate.complete(Unit)
        assertEquals("local", pending.await())
        runCurrent()
        assertTrue(engine.closed)
        assertEquals(listOf("route-1"), engine.stopped)
        assertEquals(P2pStreamingState.Idle, playback.state.value)
    }

    @Test fun reclaimUsesTheDeltaAndClearsBusyStateOnFailure() = runTest {
        val engine = Engine()
        val playback = streams(engine)
        engine.beforeReclaim = { error("cache unavailable") }
        assertFailsWith<IllegalStateException> { playback.clearCache() }
        assertFalse(playback.cacheState.value.isClearing)
        engine.beforeReclaim = { assertTrue(playback.cacheState.value.isClearing) }
        assertEquals(P2pCacheClearResult(90, 110, 10), playback.clearCache())
        assertEquals(P2pCacheUiState(110, 10, false, true), playback.cacheState.value)
    }
}
