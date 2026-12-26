package com.nuvio.app.features.downloads

import com.nuvio.app.core.storage.BufferedStoreWrite
import com.nuvio.app.features.p2p.P2pSettingsRepository
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.player.SubtitleRequestExtras
import com.nuvio.app.features.player.addonSubtitleRequests
import com.nuvio.app.features.streams.StreamItem
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.getString

object DownloadsRepository {
    private val _uiState = MutableStateFlow(DownloadsUiState())
    val uiState: StateFlow<DownloadsUiState> = _uiState.asStateFlow()

    private val _hasUnseenCompleted = MutableStateFlow(false)
    val hasUnseenCompleted: StateFlow<Boolean> = _hasUnseenCompleted.asStateFlow()

    // A queue operation publishes a whole list. Serialize its read through commit with progress
    // callbacks, so it cannot roll back a completed transfer or write into a newly loaded profile.
    private val storageLock = SynchronizedObject()
    // The active profile may already have changed by the time a pending write runs.
    private data class Checkpoint(val profileId: Int, val items: List<DownloadItem>)
    private val writes = BufferedStoreWrite<Checkpoint>(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        intervalMs = 5_000L,
    ) { snapshot ->
        DownloadsStorage.savePayload(snapshot.profileId, DownloadsCodec.encodeItems(snapshot.items))
    }
    private val transfers = TransferDownloads(
        start = start@ { id, callbacks ->
            val item = _uiState.value.items.firstOrNull { it.id == id } ?: return@start null
            DownloadsPlatformDownloader.start(
                request = DownloadPlatformRequest(item),
                onProgress = callbacks::progress,
                onSuccess = callbacks::success,
                onFailure = callbacks::failure,
                onPaused = callbacks::paused,
            )
        },
        read = { id -> _uiState.value.items.firstOrNull { it.id == id }?.transfer },
        update = { id, transform -> mutateItem(id) { it.withTransfer(transform(it.transfer)) } },
        now = DownloadsClock::nowEpochMs,
        defaultError = { runBlocking { getString(Res.string.download_failed) } },
    )
    private val queue = ManageDownloadQueue(
        transfers = transfers,
        items = { _uiState.value.items },
        restore = DownloadsPlatformDownloader::restoreItem,
        removeFiles = ::removeFiles,
        publish = ::publish,
        persist = ::persist,
    )
    private var loadedProfileId: Int? = null
    private var nextDownloadOrdinal = 0L

    fun ensureLoaded() = synchronized(storageLock) {
        if (loadedProfileId == null) loadFromDisk()
    }

    fun onProfileChanged() = synchronized(storageLock) {
        if (loadedProfileId == ProfileRepository.activeProfileId) return@synchronized
        transfers.cancelAll()
        writes.flush()
        loadFromDisk()
    }

    internal fun flushProgress() = synchronized(storageLock) { writes.flush() }

    fun markCompletedSeen() {
        _hasUnseenCompleted.value = false
    }

    fun clearLocalState() = synchronized(storageLock) {
        transfers.cancelAll()
        writes.discard()
        loadedProfileId = null
        _hasUnseenCompleted.value = false
        _uiState.value = DownloadsUiState()
        notifyLiveStatusPlatform()
    }

    fun findPlayableDownloadByVideoId(videoId: String?): DownloadItem? {
        ensureLoaded()
        return _uiState.value.items.playableDownload(videoId) { isPlayableDownload(it) }
    }

    fun findPlayableDownload(
        parentMetaId: String,
        seasonNumber: Int? = null,
        episodeNumber: Int? = null,
        videoId: String? = null,
    ): DownloadItem? {
        ensureLoaded()
        return _uiState.value.items.playableDownload(videoId, parentMetaId, seasonNumber, episodeNumber) {
            isPlayableDownload(it)
        }
    }

    fun playableLocalFileUri(item: DownloadItem): String? {
        ensureLoaded()
        if (item.status != DownloadStatus.Completed) return null
        val resolvedUri = DownloadsPlatformDownloader.resolveLocalFileUri(
            localFileUri = item.localFileUri,
            destinationFileName = item.fileName,
        ) ?: return null

        if (resolvedUri != item.localFileUri) {
            mutateItem(item.id) { current ->
                if (current.fileName == item.fileName) {
                    current.copy(
                        localFileUri = resolvedUri,
                        updatedAtEpochMs = DownloadsClock.nowEpochMs(),
                    )
                } else {
                    current
                }
            }
        }

        return resolvedUri
    }

    fun enqueueFromStream(
        contentType: String,
        videoId: String,
        parentMetaId: String,
        parentMetaType: String,
        title: String,
        logo: String?,
        poster: String?,
        background: String?,
        seasonNumber: Int?,
        episodeNumber: Int?,
        episodeTitle: String?,
        episodeThumbnail: String?,
        stream: StreamItem,
    ): DownloadEnqueueResult = synchronized(storageLock) {
        ensureLoaded()

        val source = when (val plan = stream.planDownload(P2pSettingsRepository.isVisible) {
            P2pSettingsRepository.ensureLoaded()
            P2pSettingsRepository.uiState.value.p2pEnabled
        }) {
            is DownloadPlan.Source -> plan
            is DownloadPlan.Rejected -> return@synchronized plan.reason
        }
        val sourceUrl = source.url
        val torrentSource = source.torrent

        val now = DownloadsClock.nowEpochMs()
        val logicalKey = downloadContentKey(
            parentMetaId = parentMetaId,
            seasonNumber = seasonNumber,
            episodeNumber = episodeNumber,
        )

        enqueueDownload(
            items = _uiState.value.items,
            logicalKey = logicalKey,
            cancel = transfers::cancel,
            removeFiles = ::removeFiles,
            create = {
                val downloadId = nextDownloadId(now)
                val fileName = downloadFileName(
                    title = title,
                    seasonNumber = seasonNumber,
                    episodeNumber = episodeNumber,
                    episodeTitle = episodeTitle,
                    fallbackTitle = stream.streamLabel,
                    sourceUrl = sourceUrl,
                    sourceFileName = stream.behaviorHints.filename,
                    downloadId = downloadId,
                )

                DownloadItem(
                    id = downloadId,
                    contentType = contentType,
                    parentMetaId = parentMetaId,
                    parentMetaType = parentMetaType,
                    videoId = videoId,
                    title = title,
                    logo = logo,
                    poster = poster,
                    background = background,
                    seasonNumber = seasonNumber,
                    episodeNumber = episodeNumber,
                    episodeTitle = episodeTitle,
                    episodeThumbnail = episodeThumbnail,
                    streamTitle = stream.streamLabel,
                    streamSubtitle = stream.streamSubtitle,
                    providerName = stream.addonName,
                    providerAddonId = stream.addonId,
                    sourceUrl = sourceUrl,
                    sourceHeaders = sanitizeDownloadRequestHeaders(stream.behaviorHints.proxyHeaders?.request),
                    sourceResponseHeaders = sanitizeDownloadResponseHeaders(stream.behaviorHints.proxyHeaders?.response),
                    torrentSource = torrentSource,
                    subtitleRequests = addonSubtitleRequests(
                        type = contentType,
                        videoId = videoId,
                        extras = SubtitleRequestExtras.from(stream.behaviorHints, sourceUrl),
                    ),
                    sourceSubtitles = stream.externalSubtitles,
                    localFileUri = null,
                    fileName = fileName,
                    status = DownloadStatus.Downloading,
                    downloadedBytes = 0L,
                    totalBytes = null,
                    errorMessage = null,
                    createdAtEpochMs = now,
                    updatedAtEpochMs = now,
                )
            },
            publish = ::publish,
            persist = ::persist,
            begin = transfers::begin,
        )
    }

    fun pauseDownload(downloadId: String) = synchronized(storageLock) {
        ensureLoaded()
        transfers.pause(downloadId)
    }

    fun pauseActiveDownloads() = synchronized(storageLock) {
        ensureLoaded()
        queue.pauseActive()
    }

    fun resumePausedDownloads() = synchronized(storageLock) {
        ensureLoaded()
        queue.resumePaused()
    }

    fun resumeDownload(downloadId: String) = synchronized(storageLock) {
        ensureLoaded()
        transfers.resume(downloadId)
    }

    fun retryDownload(downloadId: String) {
        resumeDownload(downloadId)
    }

    internal fun reattachBackgroundDownload(downloadId: String) = synchronized(storageLock) {
        if (loadedProfileId != null) queue.reattach(downloadId)
    }

    fun cancelDownload(downloadId: String) = synchronized(storageLock) {
        ensureLoaded()
        queue.cancel(downloadId)
    }

    private fun removeFiles(item: DownloadItem) {
        DownloadsPlatformDownloader.removeFile(playableLocalFileUri(item) ?: item.localFileUri)
        DownloadsPlatformDownloader.removePartialFile(item.fileName)
    }

    private fun loadFromDisk() {
        _hasUnseenCompleted.value = false
        val profileId = ProfileRepository.activeProfileId
        loadedProfileId = profileId
        val payload = DownloadsStorage.loadPayload(profileId).orEmpty().trim()
        if (payload.isEmpty()) {
            _uiState.value = DownloadsUiState()
            notifyLiveStatusPlatform()
            return
        }

        // Resolve moved files on playback or removal, without scanning the disk at profile entry.
        queue.restoreQueue(DownloadsCodec.decodeItems(payload)) { normalized ->
            _uiState.value = DownloadsUiState(normalized)
            notifyLiveStatusPlatform()
        }
    }

    private fun mutateItem(downloadId: String, transform: (DownloadItem) -> DownloadItem): Unit = synchronized(storageLock) {
        val snapshot = _uiState.value
        val index = snapshot.items.indexOfFirst { it.id == downloadId }
        if (index < 0) return@synchronized
        val current = snapshot.items[index]
        val updated = transform(current)
        if (updated == current) return@synchronized
        val items = snapshot.items.toMutableList().apply { set(index, updated) }
        _uiState.value = DownloadsUiState(items)
        if (updated.status == DownloadStatus.Completed && current.status != DownloadStatus.Completed) {
            _hasUnseenCompleted.value = true
        }
        notifyLiveStatusPlatform()
        if (current.status == DownloadStatus.Downloading && updated.status == DownloadStatus.Downloading) {
            loadedProfileId?.let { writes.schedule(Checkpoint(it, items)) }
        } else {
            persist()
        }
    }

    private fun publish(items: List<DownloadItem>) {
        if (items.hasNewlyCompleted(_uiState.value.items)) {
            _hasUnseenCompleted.value = true
        }
        _uiState.value = DownloadsUiState(
            items = items,
        )
        notifyLiveStatusPlatform()
    }

    private fun notifyLiveStatusPlatform() {
        runCatching {
            DownloadsLiveStatusPlatform.onItemsChanged(_uiState.value.items)
        }
    }

    private fun persist() = synchronized(storageLock) {
        val profileId = loadedProfileId ?: return@synchronized
        writes.flush(Checkpoint(profileId, _uiState.value.items))
    }

    private fun nextDownloadId(nowEpochMs: Long): String {
        nextDownloadOrdinal += 1L
        return buildString {
            append(nowEpochMs.toString(36))
            append('_')
            append(nextDownloadOrdinal.toString(36))
        }
    }

    internal fun isPlayableDownload(item: DownloadItem): Boolean =
        item.status == DownloadStatus.Completed &&
            DownloadsPlatformDownloader.resolveLocalFileUri(
                localFileUri = item.localFileUri,
                destinationFileName = item.fileName,
            ) != null
}

@Serializable
private data class StoredDownloadsPayload(
    val items: List<DownloadItem> = emptyList(),
)

private object DownloadsCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun decodeItems(payload: String): List<DownloadItem> =
        runCatching {
            json.decodeFromString<StoredDownloadsPayload>(payload).items
        }.getOrDefault(emptyList())

    fun encodeItems(items: Collection<DownloadItem>): String =
        json.encodeToString(
            StoredDownloadsPayload(
                items = items.toList(),
            ),
        )
}
