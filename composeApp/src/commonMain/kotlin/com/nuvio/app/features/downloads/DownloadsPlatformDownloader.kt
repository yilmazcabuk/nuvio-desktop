package com.nuvio.app.features.downloads


internal data class DownloadPlatformRequest(
    val item: DownloadItem,
) {
    val sourceUrl: String get() = item.sourceUrl
    val sourceHeaders: Map<String, String> get() = item.sourceHeaders
    val destinationFileName: String get() = item.fileName
}

internal expect object DownloadsPlatformDownloader {
    fun start(
        request: DownloadPlatformRequest,
        onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit,
        onSuccess: (localFileUri: String, totalBytes: Long?) -> Unit,
        onFailure: (message: String) -> Unit,
        onPaused: () -> Unit,
    ): DownloadsTaskHandle

    fun restoreItem(item: DownloadItem): DownloadItem

    fun removeFile(localFileUri: String?): Boolean

    fun removePartialFile(destinationFileName: String): Boolean

    fun resolveLocalFileUri(localFileUri: String?, destinationFileName: String): String?

    fun openDownloadsDirectory(): Boolean
}

internal fun DownloadItem.restorePaused(): DownloadItem =
    if (status == DownloadStatus.Downloading) copy(status = DownloadStatus.Paused, errorMessage = null) else this

internal suspend fun DownloadPlatformRequest.transferFromSource(
    partialBytes: () -> Long,
    transfer: suspend (DownloadPlatformRequest) -> Long?,
): Long? {
    val source = item.torrentSource ?: return transfer(this)
    return transferFromTorrentStream(item, source, partialBytes) { streamUrl ->
        transfer(DownloadPlatformRequest(item.copy(sourceUrl = streamUrl, sourceHeaders = emptyMap())))
    }
}
