package com.nuvio.app.features.p2p

import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The commands mutex serializes changes to native handles. The much shorter publication lock lets
 * stop invalidate a pending start without waiting for metadata. Native calls never hold this lock.
 * The event-polling iOS adapter serializes stop with the other commands, too.
 */
class StreamTorrent(
    private val scope: CoroutineScope,
    private val configuration: () -> P2pEngineConfiguration,
    private val createEngine: suspend (P2pEngineConfiguration) -> P2pEngine,
    private val defaultTrackers: List<String>,
    private val unknownError: () -> String,
    private val commandsContext: CoroutineContext = EmptyCoroutineContext,
    private val serializeStop: Boolean = false,
    private val startException: (Throwable, String) -> Throwable = { error, _ -> error },
    private val diagnostic: (String) -> Unit = {},
) : P2pStreams {
    private val commands = Mutex()
    private var engine: P2pEngine? = null
    private var engineConfiguration: P2pEngineConfiguration? = null
    private var events: Job? = null
    private val knownTorrents = mutableSetOf<String>()
    private val downloads = mutableSetOf<String>()
    private val cache = MutableStateFlow(P2pCacheUiState())
    override val cacheState = cache.asStateFlow()

    private val publication = Mutex()
    private var generation = 0L
    private var sampling: Job? = null
    private var currentRoute: P2pRoute? = null
    private val playingTorrent = MutableStateFlow<String?>(null)
    private val playback = MutableStateFlow<P2pStreamingState>(P2pStreamingState.Idle)
    override val state = playback.asStateFlow()

    private suspend fun engine(): P2pEngine {
        // An immediate stop can wake a download waiter before its cleanup coroutine takes the lock.
        // Release the detached route before opening the same torrent or replacing the native handle.
        if (publication.withLock { currentRoute != null && playingTorrent.value == null }) releaseRoute()
        val wanted = configuration()
        engine?.takeIf {
            engineConfiguration == wanted || downloads.isNotEmpty() || playingTorrent.value != null
        }?.let { return it }
        closeEngine()
        currentCoroutineContext().ensureActive()
        return createEngine(wanted).also { active ->
            engine = active
            engineConfiguration = wanted
            events = scope.launch { active.observe(EngineEvents()) }
        }
    }

    private suspend fun closeEngine() {
        val active = engine ?: return
        withContext(NonCancellable) {
            events?.cancelAndJoin()
            events = null
            engine = null
            engineConfiguration = null
            knownTorrents.clear()
            active.close()
        }
    }

    override suspend fun startStream(request: P2pStreamRequest): String = withContext(commandsContext) {
        commands.withLock {
            val token = invalidate()
            var prepared: P2pRoute? = null
            var starting: Job? = null
            val phase = MutableStateFlow("stop_previous")
            fun enter(name: String) {
                phase.value = name
                diagnostic("start generation=$token phase=$name")
            }
            try {
                releaseRoute()
                publication.withLock {
                    requireCurrent(token)
                    playback.value = P2pStreamingState.Connecting()
                }
                enter("build_magnet")
                val magnet = buildP2pMagnetUri(request.infoHash, defaultTrackers + request.trackers)
                enter("ensure_engine")
                val active = engine()
                val baseline = active.stats().payloadDownloaded
                publication.withLock { requireCurrent(token) }
                starting = scope.launch { pollStartup(active, token) { phase.value } }
                enter("add_magnet")
                val hash = canonicalP2pInfoHash(request.infoHash)
                val torrentId = if (hash in knownTorrents) hash else active.addMagnet(magnet).also(knownTorrents::add)
                publication.withLock { requireCurrent(token) }
                enter("prepare_stream")
                val route = active.prepare(torrentId, request)
                prepared = route
                currentCoroutineContext().ensureActive()
                enter("attach_route")
                val initial = active.stats().streaming(route.url, baseline, null)
                publication.withLock {
                    requireCurrent(token)
                    currentRoute = route
                    playingTorrent.value = torrentId
                    playback.value = initial
                    sampling = scope.launch { poll(active, route, token, baseline) }
                    prepared = null // The lifecycle now owns cleanup.
                }
                diagnostic("stream ready generation=$token fileIndex=${route.fileIndex} fileBytes=${route.fileSize}")
                route.url
            } catch (error: Throwable) {
                val cancelled = error is CancellationException
                val message = error.message ?: if (cancelled) "" else unknownError()
                withContext(NonCancellable) {
                    publication.withLock {
                        if (token == generation) {
                            generation++
                            playingTorrent.value = null
                            playback.value = if (cancelled) P2pStreamingState.Idle else P2pStreamingState.Error(message)
                        }
                    }
                    prepared?.let { engine?.stop(it.id) }
                    releaseRoute()
                }
                if (cancelled) throw error
                diagnostic("stream failed generation=$token phase=${phase.value}")
                throw startException(error, message)
            } finally {
                withContext(NonCancellable) { starting?.cancelAndJoin() }
            }
        }
    }

    private fun requireCurrent(token: Long) {
        if (token != generation) throw CancellationException("P2P stream start was cancelled")
    }

    private suspend fun pollStartup(active: P2pEngine, token: Long, phase: () -> String) {
        while (currentCoroutineContext().isActive) {
            val snapshot = runCatching { active.stats() }.getOrNull()
            publication.withLock {
                if (token != generation || playback.value !is P2pStreamingState.Connecting) return
                if (snapshot != null) playback.value = P2pStreamingState.Connecting(
                    phase(), snapshot.downloadSpeed, snapshot.uploadSpeed, snapshot.peers, snapshot.seeds,
                )
            }
            if (snapshot != null) diagnostic(
                "startupSample generation=$token phase=${phase()} peers=${snapshot.peers} seeds=${snapshot.seeds} " +
                    "downBps=${snapshot.downloadSpeed} upBps=${snapshot.uploadSpeed}",
            )
            delay(1_000)
        }
    }

    private suspend fun poll(active: P2pEngine, route: P2pRoute, token: Long, baseline: Long) {
        while (currentCoroutineContext().isActive) {
            try {
                val progress = active.routeStats(route)
                val stats = active.stats()
                publication.withLock {
                    if (token != generation) return
                    val previous = playback.value as? P2pStreamingState.Streaming ?: return
                    playback.value = stats.streaming(route.url, baseline, progress, previous)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                publication.withLock {
                    if (token == generation) {
                        playback.value = P2pStreamingState.Error(error.message ?: "Torrent stream stopped unexpectedly")
                    }
                }
                return
            }
            delay(250)
        }
    }

    override fun stopStream() = scheduleStop(shutdown = false)
    override fun shutdown() = scheduleStop(shutdown = true)

    private fun scheduleStop(shutdown: Boolean) {
        if (serializeStop) {
            scope.launch {
                commands.withLock {
                    invalidate()
                    stopLocked(shutdown)
                }
            }
        } else {
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                val token = invalidate()
                scope.launch {
                    commands.withLock {
                        val stillStopped = publication.withLock {
                            token == generation || (shutdown && playback.value is P2pStreamingState.Idle)
                        }
                        if (stillStopped) stopLocked(shutdown)
                    }
                }
            }
        }
    }

    private suspend fun stopLocked(shutdown: Boolean) {
        releaseRoute()
        if (shutdown && downloads.isEmpty()) closeEngine()
    }

    private suspend fun invalidate(): Long = publication.withLock {
        generation++
        sampling?.cancel()
        playingTorrent.value = null
        playback.value = P2pStreamingState.Idle
        generation
    }

    /** Called under commands. A new start also releases a route whose scheduled stop is still queued. */
    private suspend fun releaseRoute() = withContext(NonCancellable) {
        val (route, job) = publication.withLock {
            val detached = currentRoute to sampling
            currentRoute = null
            sampling = null
            detached
        }
        job?.cancelAndJoin()
        if (route != null) engine?.stop(route.id)
        Unit
    }

    override suspend fun clearCache(): P2pCacheClearResult = withContext(commandsContext) {
        commands.withLock {
            requireIdleP2pCache(state.value, downloads.isNotEmpty())
            cache.update { it.copy(isClearing = true) }
            try {
                val active = engine()
                val before = active.stats()
                active.reclaimCache()
                val after = active.stats()
                updateCache(after.diskUsed, after.diskProtected)
                after.clearedSince(before)
            } finally {
                cache.update { it.copy(isClearing = false) }
            }
        }
    }

    fun updateCache(used: Long, protectedBytes: Long) {
        cache.update { it.copy(usedBytes = used, protectedBytes = protectedBytes, hasMeasurement = true) }
    }

    override suspend fun openDownloadStream(request: P2pStreamRequest): P2pDownloadStream {
        val hash = canonicalP2pInfoHash(request.infoHash)
        var opened: P2pDownloadStream? = null
        try {
            while (true) {
                playingTorrent.first { it != hash }
                withContext(commandsContext) {
                    commands.withLock {
                        if (playingTorrent.value == hash) return@withLock
                        val active = engine()
                        val torrentId = if (hash in knownTorrents) hash else withP2pMetadataTimeout {
                            active.addMagnet(buildP2pMagnetUri(hash, defaultTrackers + request.trackers))
                        }.also(knownTorrents::add)
                        val stream = active.prepareDownload(torrentId, request)
                        downloads += stream.id
                        opened = stream
                    }
                }
                currentCoroutineContext().ensureActive()
                opened?.let { return it }
            }
        } catch (cancelled: CancellationException) {
            opened?.let { closeDownloadStream(it.id) }
            throw cancelled
        }
    }

    override suspend fun downloadStreamStats(streamId: String): P2pDownloadStreamStats? = withContext(commandsContext) {
        commands.withLock { if (streamId in downloads) engine?.downloadStats(streamId) else null }
    }

    override suspend fun closeDownloadStream(streamId: String): Unit = withContext(commandsContext + NonCancellable) {
        commands.withLock {
            if (!downloads.remove(streamId)) return@withLock
            engine?.stop(streamId)
            if (downloads.isEmpty() && publication.withLock { currentRoute == null }) closeEngine()
        }
    }

    private inner class EngineEvents : P2pEngineEvents {
        override fun cache(used: Long, protectedBytes: Long) = updateCache(used, protectedBytes)

        override suspend fun torrentError(requestId: Long, torrentId: String?, message: String?) {
            publication.withLock {
                val error = unexpectedTorrentError(requestId, torrentId, playingTorrent.value, message, unknownError())
                    ?: return
                generation++
                sampling?.cancel()
                playback.value = error
            }
        }

        override suspend fun streamStopped(requestId: Long, streamId: String?, message: String?) {
            publication.withLock {
                if (playingTorrent.value == null) return
                val error = unexpectedStreamStopError(requestId, streamId, currentRoute?.id, message, unknownError())
                    ?: return
                generation++
                sampling?.cancel()
                currentRoute = null
                playingTorrent.value = null
                playback.value = error
            }
        }
    }
}
