package com.nuvio.app.features.p2p

import co.touchlab.kermit.Logger
import com.nuvio.app.core.i18n.localizedP2pUnknownTorrentError
import com.nuvio.engine.NuvioEngine
import com.nuvio.engine.NuvioEventType
import com.nuvio.engine.NuvioStreamMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val log = Logger.withTag("P2pStreamingEngine")
private val diagnostics = Logger.withTag("NuvioP2PDiag")

internal fun jvmTorrentPlayback(
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    createEngine: suspend (P2pEngineConfiguration) -> P2pEngine,
) = StreamTorrent(
    scope = scope,
    configuration = ::currentP2pConfiguration,
    createEngine = createEngine,
    defaultTrackers = defaultP2pTrackers,
    unknownError = ::localizedP2pUnknownTorrentError,
    commandsContext = Dispatchers.IO,
    diagnostic = { message -> diagnostics.i { message } },
)

internal class JvmTorrentEngine(
    private val engine: NuvioEngine,
    private val onClosed: () -> Unit = {},
) : P2pEngine {
    private var nextSampleMs = 0L

    override suspend fun addMagnet(uri: String) = engine.addMagnet(uri)

    override suspend fun prepare(torrentId: String, request: P2pStreamRequest): P2pRoute {
        val stream = engine.prepareStream(torrentId, request.fileIdx, request.filename)
        return P2pRoute(stream.id, stream.url, stream.fileIndex, stream.fileSize)
    }

    override suspend fun prepareDownload(torrentId: String, request: P2pStreamRequest): P2pDownloadStream {
        val stream = withContext(NonCancellable) {
            engine.prepareStream(
                torrentId = torrentId,
                fileIndex = request.fileIdx,
                filenameHint = request.filename,
                mode = NuvioStreamMode.DOWNLOAD,
            )
        }
        return P2pDownloadStream(stream.id, stream.url)
    }

    override suspend fun downloadStats(streamId: String): P2pDownloadStreamStats? = try {
        val stats = engine.currentStreamStats(streamId)
        P2pDownloadStreamStats(stats.connectedPeers, stats.connectedSeeds, stats.downloadRateBytesPerSecond)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        log.w(error) { "Error sampling Nuvio Engine download stream" }
        null
    }

    override suspend fun stop(streamId: String) {
        try {
            engine.stopStream(streamId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            log.w(error) { "Error stopping Nuvio Engine stream route" }
        }
    }

    override suspend fun close() {
        try {
            engine.shutdown()
        } catch (error: Exception) {
            log.w(error) { "Error shutting down Nuvio Engine" }
        } finally {
            onClosed()
        }
    }

    override suspend fun reclaimCache() {
        engine.reclaimDiskCache(0L)
        // Allow the native engine's next one-second sample to reach the stats flow.
        delay(1_100L)
    }

    override fun stats(): P2pAggregateStats = with(engine.stats.value) {
        P2pAggregateStats(
            connectedPeers, connectedSeeds, downloadRateBytesPerSecond, uploadRateBytesPerSecond,
            totalPayloadDownloadBytes, diskCacheUsedBytes, diskCacheProtectedBytes, diskCacheReclaimedBytes,
        )
    }

    override suspend fun routeStats(route: P2pRoute): P2pRouteStats? {
        val sample = try {
            engine.currentStreamStats(route.id)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            log.w(error) { "Error sampling Nuvio Engine stream progress" }
            null
        }
        val now = System.nanoTime() / 1_000_000L
        if (now >= nextSampleMs) {
            nextSampleMs = now + 1_000L
            val aggregate = engine.stats.value
            diagnostics.i {
                "sample stream=${route.id.take(12)} " +
                    "http=${aggregate.activeHttpRequests} pendingReads=${aggregate.pendingPieceReads} " +
                    "peers=${aggregate.connectedPeers} seeds=${aggregate.connectedSeeds} " +
                    "known=${aggregate.knownPeers} candidates=${aggregate.connectCandidates} " +
                    "interested=${aggregate.interestedPeers} unchoked=${aggregate.unchokedPeers} " +
                    "downloading=${aggregate.downloadingPeers} snubbed=${aggregate.snubbedPeers} " +
                    "connecting=${aggregate.connectingPeers} handshaking=${aggregate.handshakingPeers} " +
                    "targetPeers=${aggregate.targetPiecePeers} " +
                    "targetUnchoked=${aggregate.targetPieceUnchokedPeers} " +
                    "targetDownloading=${aggregate.targetPieceDownloadingPeers} " +
                    "offTargetDownloading=${aggregate.offTargetDownloadingPeers} " +
                    "pendingBlocks=${aggregate.pendingBlockRequests} " +
                    "targetBlocks=${aggregate.targetBlockRequests} " +
                    "timedOutBlocks=${aggregate.timedOutBlockRequests} " +
                    "downBps=${aggregate.downloadRateBytesPerSecond} upBps=${aggregate.uploadRateBytesPerSecond} " +
                    "payloadDown=${aggregate.totalPayloadDownloadBytes} " +
                    "trackerReplies=${aggregate.trackerReplyEvents} " +
                    "trackerErrors=${aggregate.trackerErrorEvents} " +
                    "trackerPeers=${aggregate.trackerPeersReturned} " +
                    "dhtReplies=${aggregate.dhtReplyEvents} dhtPeers=${aggregate.dhtPeersReturned} " +
                    "peerConnects=${aggregate.peerConnectEvents} " +
                    "peerDisconnects=${aggregate.peerDisconnectEvents} " +
                    "disconnectTimeouts=${aggregate.peerDisconnectTimeouts} " +
                    "disconnectConnectFailures=${aggregate.peerDisconnectConnectFailures} " +
                    "disconnectRedundant=${aggregate.peerDisconnectRedundant} " +
                    "disconnectTurnover=${aggregate.peerDisconnectTurnover} " +
                    "disconnectOther=${aggregate.peerDisconnectOther} " +
                    "finishedTransitions=${aggregate.torrentFinishedEvents} " +
                    "contiguous=${sample?.contiguousReadyBytes ?: -1L} " +
                    "verified=${sample?.verifiedFileBytes ?: -1L} delivered=${sample?.deliveredBytes ?: -1L} " +
                    "demands=${sample?.activeDemands ?: -1} scheduledPieces=${sample?.scheduledPieces ?: -1} " +
                    "blockingPieces=${sample?.blockingPieces ?: -1} " +
                    "blockingPrimary=${sample?.primaryBlockingPiece ?: -1} " +
                    "blockingSecondary=${sample?.secondaryBlockingPiece ?: -1} " +
                    "demandPrimary=${sample?.primaryDemandStart ?: -1L}-${sample?.primaryDemandEnd ?: -1L} " +
                    "demandSecondary=${sample?.secondaryDemandStart ?: -1L}-${sample?.secondaryDemandEnd ?: -1L} " +
                    "lastReadyPiece=${sample?.lastReadyPiece ?: -1} " +
                    "scheduleRevision=${sample?.scheduleRevision ?: -1L} " +
                    "fileBytes=${sample?.fileSize ?: route.fileSize} activeTorrents=${aggregate.activeTorrents} " +
                    "activeStreams=${aggregate.activeStreams} warm=${aggregate.warmTorrents} " +
                    "quiesced=${aggregate.quiescedTorrents} memUsed=${aggregate.memoryCacheUsedBytes} " +
                    "memHits=${aggregate.memoryCacheHits} memMisses=${aggregate.memoryCacheMisses} " +
                    "diskUsed=${aggregate.diskCacheUsedBytes} diskProtected=${aggregate.diskCacheProtectedBytes} " +
                    "diskOverBudget=${aggregate.diskCacheOverBudget}"
            }
        }
        return sample?.let {
            P2pRouteStats(it.bufferProgress, it.fileProgress, it.verifiedFileBytes, it.deliveredBytes)
        }
    }

    override suspend fun observe(events: P2pEngineEvents) {
        coroutineScope {
            launch {
                engine.stats.collect { stats ->
                    events.cache(stats.diskCacheUsedBytes, stats.diskCacheProtectedBytes)
                }
            }
            engine.events.collect { event ->
                diagnostics.i {
                    "event type=${event.type} requestId=${event.requestId} " +
                        "torrent=${event.torrentId?.take(12)} stream=${event.streamId?.take(12)}"
                }
                when (event.type) {
                    NuvioEventType.TorrentError ->
                        events.torrentError(event.requestId, event.torrentId, event.message)
                    NuvioEventType.StreamStopped ->
                        events.streamStopped(event.requestId, event.streamId, event.message)
                    else -> Unit
                }
            }
        }
    }
}
