@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.nuvio.app.features.p2p

import cnames.structs.nuvio_engine
import com.nuvio.app.features.p2p.native.NUVIO_ENGINE_EVENT_DISK_CACHE_RECLAIMED
import com.nuvio.app.features.p2p.native.NUVIO_ENGINE_EVENT_STREAM_PREPARED
import com.nuvio.app.features.p2p.native.NUVIO_ENGINE_EVENT_STREAM_STOPPED
import com.nuvio.app.features.p2p.native.NUVIO_ENGINE_EVENT_TORRENT_ERROR
import com.nuvio.app.features.p2p.native.NUVIO_ENGINE_EVENT_TORRENT_METADATA_READY
import com.nuvio.app.features.p2p.native.NUVIO_ENGINE_STATUS_NO_EVENT
import com.nuvio.app.features.p2p.native.NUVIO_ENGINE_STATUS_OK
import com.nuvio.app.features.p2p.native.NUVIO_ENGINE_STORAGE_DISK
import com.nuvio.app.features.p2p.native.NUVIO_ENGINE_STORAGE_MEMORY
import com.nuvio.app.features.p2p.native.NUVIO_ENGINE_STREAM_FLAG_VERIFIED_ONLY
import com.nuvio.app.features.p2p.native.NUVIO_ENGINE_TORRENT_PROFILE_BALANCED
import com.nuvio.app.features.p2p.native.NUVIO_ENGINE_TORRENT_PROFILE_FAST
import com.nuvio.app.features.p2p.native.NUVIO_ENGINE_TORRENT_PROFILE_SOFT
import com.nuvio.app.features.p2p.native.NUVIO_ENGINE_UPLOAD_DISABLED
import com.nuvio.app.features.p2p.native.NUVIO_ENGINE_UPLOAD_UNLIMITED
import com.nuvio.app.features.p2p.native.nuvio_engine_add_torrent
import com.nuvio.app.features.p2p.native.nuvio_engine_config
import com.nuvio.app.features.p2p.native.nuvio_engine_config_init_sized
import com.nuvio.app.features.p2p.native.nuvio_engine_create
import com.nuvio.app.features.p2p.native.nuvio_engine_destroy
import com.nuvio.app.features.p2p.native.nuvio_engine_event
import com.nuvio.app.features.p2p.native.nuvio_engine_event_init_sized
import com.nuvio.app.features.p2p.native.nuvio_engine_get_stats
import com.nuvio.app.features.p2p.native.nuvio_engine_get_stream_stats
import com.nuvio.app.features.p2p.native.nuvio_engine_poll_event
import com.nuvio.app.features.p2p.native.nuvio_engine_prepare_stream
import com.nuvio.app.features.p2p.native.nuvio_engine_reclaim_disk_cache
import com.nuvio.app.features.p2p.native.nuvio_engine_stats
import com.nuvio.app.features.p2p.native.nuvio_engine_stats_init_sized
import com.nuvio.app.features.p2p.native.nuvio_engine_status_message
import com.nuvio.app.features.p2p.native.nuvio_engine_stop_stream
import com.nuvio.app.features.p2p.native.nuvio_engine_stream_request
import com.nuvio.app.features.p2p.native.nuvio_engine_stream_request_init_sized
import com.nuvio.app.features.p2p.native.nuvio_engine_stream_stats
import com.nuvio.app.features.p2p.native.nuvio_engine_stream_stats_init_sized
import com.nuvio.app.features.p2p.native.nuvio_engine_torrent_request
import com.nuvio.app.features.p2p.native.nuvio_engine_torrent_request_init_sized
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.ULongVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.cstr
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.toKString
import kotlinx.cinterop.value
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import platform.Foundation.NSFileManager
import platform.Foundation.NSHomeDirectory
import platform.Foundation.NSLog
import platform.Foundation.NSProcessInfo

private const val CacheStatsPollIntervalMs = 1_000L
private const val MemoryCacheCapacityBytes = 64L * 1024L * 1024L

internal actual val platformTorrentStreams: P2pStreams = StreamTorrent(
    scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    configuration = ::currentP2pConfiguration,
    createEngine = { IosTorrentEngine(it) },
    defaultTrackers = defaultP2pTrackers,
    unknownError = { "Unable to start torrent stream" },
    serializeStop = true,
    startException = { _, message -> P2pStreamingException(message) },
    diagnostic = { message -> NSLog("NuvioP2PDiag: $message") },
)

private class IosTorrentEngine(configuration: P2pEngineConfiguration) : P2pEngine {
    private data class NativeEvent(
        val type: UInt,
        val requestId: ULong,
        val torrentId: String?,
        val message: String?,
        val fileIndex: UInt?,
        val fileSize: ULong,
        val streamId: String?,
        val streamUrl: String?,
    )

    private data class StreamStats(
        val fileSize: Long,
        val contiguousReady: Long,
        val verified: Long,
        val delivered: Long,
    )

    private val handle = create(configuration)

    private fun create(configuration: P2pEngineConfiguration): CPointer<nuvio_engine> {
        val stateDirectory = "${NSHomeDirectory()}/Library/Application Support/NuvioEngine/state"
        val cacheDirectory = "${NSHomeDirectory()}/Library/Caches/NuvioEngine"
        createDirectory(stateDirectory)
        createDirectory(cacheDirectory)
        migrateNestedPayloadDirectory(cacheDirectory)
        val created = memScoped {
            val config = alloc<nuvio_engine_config>()
            nuvio_engine_config_init_sized(config.ptr, sizeOf<nuvio_engine_config>().toUInt())
            config.data_directory = stateDirectory.cstr.getPointer(this)
            config.cache_directory = cacheDirectory.cstr.getPointer(this)
            config.memory_cache_capacity_bytes = MemoryCacheCapacityBytes.toULong()
            config.disk_cache_capacity_bytes = configuration.cacheSize.bytes.toULong()
            config.storage_mode = if (configuration.cacheSize == P2pCacheSize.MEMORY_ONLY) {
                NUVIO_ENGINE_STORAGE_MEMORY
            } else {
                NUVIO_ENGINE_STORAGE_DISK
            }
            config.memory_storage_capacity_bytes = p2pMemoryStorageCapacityBytes(
                totalMemoryBytes = NSProcessInfo.processInfo.physicalMemory.toLong(),
                lowRamDevice = false,
            ).toULong()
            config.upload_mode = if (configuration.uploadEnabled) {
                NUVIO_ENGINE_UPLOAD_UNLIMITED
            } else {
                NUVIO_ENGINE_UPLOAD_DISABLED
            }
            config.upload_limit_bytes_per_second = 0uL
            config.stream_inactivity_timeout_milliseconds = 0u
            config.warm_torrent_timeout_milliseconds = 60_000u
            config.tls_ca_bundle_path = null
            config.torrent_profile = when (configuration.torrentProfile) {
                P2pTorrentProfile.SOFT -> NUVIO_ENGINE_TORRENT_PROFILE_SOFT
                P2pTorrentProfile.BALANCED -> NUVIO_ENGINE_TORRENT_PROFILE_BALANCED
                P2pTorrentProfile.FAST -> NUVIO_ENGINE_TORRENT_PROFILE_FAST
            }
            val output = alloc<CPointerVar<nuvio_engine>>()
            checkStatus(nuvio_engine_create(config.ptr, output.ptr))
            output.value ?: throw P2pStreamingException("Nuvio Engine returned an empty handle")
        }
        NSLog("NuvioP2PDiag: engine created configuration=$configuration")
        return created
    }

    override suspend fun close() {
        nuvio_engine_destroy(handle)
    }

    override suspend fun observe(events: P2pEngineEvents) {
        while (currentCoroutineContext().isActive) {
            runCatching { stats() }.getOrNull()?.let { events.cache(it.diskUsed, it.diskProtected) }
            delay(CacheStatsPollIntervalMs)
        }
    }

    override suspend fun addMagnet(uri: String): String = addMagnet(handle, uri)

    override suspend fun prepare(torrentId: String, request: P2pStreamRequest): P2pRoute =
        prepareStream(handle, torrentId, request.fileIdx, request.filename)

    override suspend fun prepareDownload(torrentId: String, request: P2pStreamRequest): P2pDownloadStream {
        val route = prepareStream(handle, torrentId, request.fileIdx, request.filename, NUVIO_ENGINE_STREAM_FLAG_VERIFIED_ONLY)
        return P2pDownloadStream(route.id, route.url)
    }

    override suspend fun stop(streamId: String) {
        runCatching { stopNativeStream(handle, streamId) }
    }

    override suspend fun reclaimCache() = reclaimDiskCache(handle)

    override fun stats(): P2pAggregateStats = readAggregateStats(handle)

    override suspend fun routeStats(route: P2pRoute): P2pRouteStats {
        val sample = readStreamStats(handle, route.id)
        return P2pRouteStats(
            bufferProgress = ratio(sample.contiguousReady, sample.fileSize),
            totalProgress = ratio(sample.verified, sample.fileSize),
            verified = sample.verified,
            delivered = sample.delivered,
        )
    }

    override suspend fun downloadStats(streamId: String): P2pDownloadStreamStats? =
        runCatching { readDownloadStreamStats(handle, streamId) }.getOrNull()

    private suspend fun addMagnet(activeEngine: CPointer<nuvio_engine>, magnet: String): String {
        val requestId = memScoped {
            val request = alloc<nuvio_engine_torrent_request>()
            nuvio_engine_torrent_request_init_sized(
                request.ptr,
                sizeOf<nuvio_engine_torrent_request>().toUInt(),
            )
            request.magnet_uri = magnet.cstr.getPointer(this)
            request.source_type = 0u
            val output = alloc<ULongVar>()
            checkStatus(nuvio_engine_add_torrent(activeEngine, request.ptr, output.ptr))
            output.value
        }
        return awaitEvent(activeEngine, requestId, NUVIO_ENGINE_EVENT_TORRENT_METADATA_READY)
            .torrentId
            ?: throw P2pStreamingException("Torrent metadata event omitted its identifier")
    }

    private suspend fun prepareStream(
        activeEngine: CPointer<nuvio_engine>,
        torrentId: String,
        fileIndex: Int?,
        filename: String?,
        flags: UInt = 0u,
    ): P2pRoute {
        val requestId = memScoped {
            val request = alloc<nuvio_engine_stream_request>()
            nuvio_engine_stream_request_init_sized(
                request.ptr,
                sizeOf<nuvio_engine_stream_request>().toUInt(),
            )
            request.torrent_id = torrentId.cstr.getPointer(this)
            request.file_index = fileIndex?.toUInt() ?: UInt.MAX_VALUE
            request.filename_hint = filename?.cstr?.getPointer(this)
            request.flags = flags
            val output = alloc<ULongVar>()
            checkStatus(nuvio_engine_prepare_stream(activeEngine, request.ptr, output.ptr))
            output.value
        }
        val event = awaitEvent(activeEngine, requestId, NUVIO_ENGINE_EVENT_STREAM_PREPARED)
        return P2pRoute(
            id = event.streamId
                ?: throw P2pStreamingException("Stream event omitted its identifier"),
            url = event.streamUrl
                ?: throw P2pStreamingException("Stream event omitted its URL"),
            fileIndex = event.fileIndex?.toInt() ?: fileIndex ?: -1,
            fileSize = event.fileSize.toLong(),
        )
    }

    private suspend fun stopNativeStream(activeEngine: CPointer<nuvio_engine>?, streamId: String) {
        if (activeEngine == null) return
        val requestId = memScoped {
            val output = alloc<ULongVar>()
            checkStatus(nuvio_engine_stop_stream(activeEngine, streamId, output.ptr))
            output.value
        }
        awaitEvent(activeEngine, requestId, NUVIO_ENGINE_EVENT_STREAM_STOPPED)
    }

    private suspend fun reclaimDiskCache(activeEngine: CPointer<nuvio_engine>) {
        val requestId = memScoped {
            val output = alloc<ULongVar>()
            checkStatus(nuvio_engine_reclaim_disk_cache(activeEngine, 0uL, output.ptr))
            output.value
        }
        awaitEvent(activeEngine, requestId, NUVIO_ENGINE_EVENT_DISK_CACHE_RECLAIMED)
    }

    private suspend fun awaitEvent(
        activeEngine: CPointer<nuvio_engine>,
        requestId: ULong,
        expectedType: UInt,
    ): NativeEvent {
        while (true) {
            currentCoroutineContext().ensureActive()
            when (val event = pollEvent(activeEngine)) {
                null -> delay(20L)
                else -> {
                    if (event.requestId == requestId && event.type == NUVIO_ENGINE_EVENT_TORRENT_ERROR) {
                        throw P2pStreamingException(event.message ?: "Torrent engine command failed")
                    }
                    if (event.requestId == requestId && event.type == expectedType) return event
                }
            }
        }
    }

    private fun pollEvent(activeEngine: CPointer<nuvio_engine>): NativeEvent? = memScoped {
        val event = alloc<nuvio_engine_event>()
        nuvio_engine_event_init_sized(event.ptr, sizeOf<nuvio_engine_event>().toUInt())
        val status = nuvio_engine_poll_event(activeEngine, event.ptr)
        if (status == NUVIO_ENGINE_STATUS_NO_EVENT) return@memScoped null
        checkStatus(status)
        NativeEvent(
            type = event.type,
            requestId = event.request_id,
            torrentId = event.torrent_id.toKString().ifBlank { null },
            message = event.message.toKString().ifBlank { null },
            fileIndex = event.file_index.takeUnless { it == UInt.MAX_VALUE },
            fileSize = event.file_size,
            streamId = event.stream_id.toKString().ifBlank { null },
            streamUrl = event.stream_url.toKString().ifBlank { null },
        )
    }

    private fun readAggregateStats(activeEngine: CPointer<nuvio_engine>): P2pAggregateStats = memScoped {
        val stats = alloc<nuvio_engine_stats>()
        nuvio_engine_stats_init_sized(stats.ptr, sizeOf<nuvio_engine_stats>().toUInt())
        checkStatus(nuvio_engine_get_stats(activeEngine, stats.ptr))
        P2pAggregateStats(
            peers = stats.connected_peers.toInt(),
            seeds = stats.connected_seeds.toInt(),
            downloadSpeed = stats.download_rate_bytes_per_second.toLong(),
            uploadSpeed = stats.upload_rate_bytes_per_second.toLong(),
            payloadDownloaded = stats.total_payload_download_bytes.toLong(),
            diskUsed = stats.disk_cache_used_bytes.toLong(),
            diskProtected = stats.disk_cache_protected_bytes.toLong(),
            diskReclaimed = stats.disk_cache_reclaimed_bytes.toLong(),
        )
    }

    private fun readStreamStats(
        activeEngine: CPointer<nuvio_engine>,
        streamId: String,
    ): StreamStats = memScoped {
        val stats = alloc<nuvio_engine_stream_stats>()
        nuvio_engine_stream_stats_init_sized(
            stats.ptr,
            sizeOf<nuvio_engine_stream_stats>().toUInt(),
        )
        checkStatus(nuvio_engine_get_stream_stats(activeEngine, streamId, stats.ptr))
        StreamStats(
            fileSize = stats.file_size.toLong(),
            contiguousReady = stats.contiguous_ready_bytes.toLong(),
            verified = stats.verified_file_bytes.toLong(),
            delivered = stats.delivered_bytes.toLong(),
        )
    }

    private fun readDownloadStreamStats(
        activeEngine: CPointer<nuvio_engine>,
        streamId: String,
    ): P2pDownloadStreamStats = memScoped {
        val stats = alloc<nuvio_engine_stream_stats>()
        nuvio_engine_stream_stats_init_sized(
            stats.ptr,
            sizeOf<nuvio_engine_stream_stats>().toUInt(),
        )
        checkStatus(nuvio_engine_get_stream_stats(activeEngine, streamId, stats.ptr))
        P2pDownloadStreamStats(
            connectedPeers = stats.connected_peers.toInt(),
            connectedSeeds = stats.connected_seeds.toInt(),
            downloadRateBytesPerSecond = stats.download_rate_bytes_per_second.toLong(),
        )
    }

    private fun checkStatus(status: UInt) {
        if (status == NUVIO_ENGINE_STATUS_OK) return
        val message = nuvio_engine_status_message(status)?.toKString()
            ?: "Nuvio Engine status $status"
        throw P2pStreamingException(message)
    }

    private fun createDirectory(path: String) {
        val manager = NSFileManager.defaultManager
        check(manager.createDirectoryAtPath(
            path,
            withIntermediateDirectories = true,
            attributes = null,
            error = null,
        )) { "Could not create Nuvio Engine directory" }
    }

    private fun migrateNestedPayloadDirectory(cacheDirectory: String) {
        val manager = NSFileManager.defaultManager
        val payloadDirectory = "$cacheDirectory/payload"
        val nestedDirectory = "$payloadDirectory/payload"
        val entries = manager.contentsOfDirectoryAtPath(nestedDirectory, error = null) ?: return
        entries.filterIsInstance<String>().forEach { name ->
            val source = "$nestedDirectory/$name"
            val target = "$payloadDirectory/$name"
            if (manager.fileExistsAtPath(target) ||
                !manager.moveItemAtPath(source, toPath = target, error = null)
            ) {
                manager.removeItemAtPath(source, error = null)
            }
        }
        manager.removeItemAtPath(nestedDirectory, error = null)
    }

    private fun ratio(value: Long, total: Long): Float =
        if (total <= 0L) 0f else (value.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f)
}
