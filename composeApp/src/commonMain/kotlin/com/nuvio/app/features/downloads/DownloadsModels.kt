@file:kotlinx.serialization.UseSerializers(
    com.nuvio.app.features.streams.StreamSubtitleSerializer::class,
    com.nuvio.app.features.downloads.DownloadTorrentSourceSerializer::class,
)

package com.nuvio.app.features.downloads

import com.nuvio.app.features.player.SubtitleAddonRequest
import com.nuvio.app.features.streams.StreamSubtitle
import kotlinx.serialization.Serializable
import kotlinx.coroutines.runBlocking
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.downloads_enqueue_missing_url
import nuvio.composeapp.generated.resources.downloads_enqueue_p2p_disabled
import nuvio.composeapp.generated.resources.downloads_enqueue_replaced
import nuvio.composeapp.generated.resources.downloads_enqueue_started
import nuvio.composeapp.generated.resources.downloads_enqueue_unsupported_format
import org.jetbrains.compose.resources.getString

@Serializable
data class DownloadItem(
    override val id: String,
    val contentType: String,
    override val parentMetaId: String,
    val parentMetaType: String,
    override val videoId: String,
    override val title: String,
    val logo: String? = null,
    val poster: String? = null,
    val background: String? = null,
    override val seasonNumber: Int? = null,
    override val episodeNumber: Int? = null,
    override val episodeTitle: String? = null,
    val episodeThumbnail: String? = null,
    val streamTitle: String,
    val streamSubtitle: String? = null,
    val providerName: String,
    val providerAddonId: String? = null,
    val sourceUrl: String,
    val sourceHeaders: Map<String, String> = emptyMap(),
    val sourceResponseHeaders: Map<String, String> = emptyMap(),
    val torrentSource: DownloadTorrentSource? = null,
    val subtitleRequests: List<SubtitleAddonRequest> = emptyList(),
    val sourceSubtitles: List<StreamSubtitle> = emptyList(),
    override val localFileUri: String? = null,
    val fileName: String,
    override val status: DownloadStatus,
    override val downloadedBytes: Long = 0L,
    override val totalBytes: Long? = null,
    val errorMessage: String? = null,
    val createdAtEpochMs: Long,
    override val updatedAtEpochMs: Long,
) : DownloadEntry {
    val displaySubtitle: String
        get() = episodeTitle.orEmpty()

    internal val transfer: DownloadTransfer
        get() = DownloadTransfer(status, downloadedBytes, totalBytes, localFileUri, errorMessage, updatedAtEpochMs)

    internal fun withTransfer(transfer: DownloadTransfer): DownloadItem = copy(
        status = transfer.status,
        downloadedBytes = transfer.downloadedBytes,
        totalBytes = transfer.totalBytes,
        localFileUri = transfer.localFileUri,
        errorMessage = transfer.errorMessage,
        updatedAtEpochMs = transfer.updatedAtEpochMs,
    )
}

data class DownloadsUiState(
    val items: List<DownloadItem> = emptyList(),
) {
    val activeItems: List<DownloadItem>
        get() = items.filter { it.status != DownloadStatus.Completed }

    val completedItems: List<DownloadItem>
        get() = items.filter { it.status == DownloadStatus.Completed }
}

fun DownloadEnqueueResult.toastMessage(): String = runBlocking {
    when (this@toastMessage) {
        DownloadEnqueueResult.Started -> getString(Res.string.downloads_enqueue_started)
        DownloadEnqueueResult.Replaced -> getString(Res.string.downloads_enqueue_replaced)
        DownloadEnqueueResult.MissingUrl -> getString(Res.string.downloads_enqueue_missing_url)
        DownloadEnqueueResult.UnsupportedFormat -> getString(Res.string.downloads_enqueue_unsupported_format)
        DownloadEnqueueResult.P2pDisabled -> getString(Res.string.downloads_enqueue_p2p_disabled)
    }
}
