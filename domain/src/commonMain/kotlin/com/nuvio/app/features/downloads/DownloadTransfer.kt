package com.nuvio.app.features.downloads

enum class DownloadStatus {
    Downloading,
    Paused,
    Completed,
    Failed,
}

data class DownloadTransfer(
    val status: DownloadStatus,
    val downloadedBytes: Long,
    val totalBytes: Long?,
    val localFileUri: String?,
    val errorMessage: String?,
    val updatedAtEpochMs: Long,
) {
    val canResume: Boolean
        get() = status == DownloadStatus.Paused || status == DownloadStatus.Failed

    fun progress(received: Long, total: Long?, now: Long) = copy(
        downloadedBytes = received.coerceAtLeast(0L),
        totalBytes = total?.takeIf { it > 0L },
        errorMessage = null,
        updatedAtEpochMs = now,
    )

    fun completed(uri: String, total: Long?, now: Long): DownloadTransfer {
        val size = total?.takeIf { it > 0L }
        return copy(
            status = DownloadStatus.Completed,
            localFileUri = uri,
            downloadedBytes = size ?: downloadedBytes,
            totalBytes = size ?: totalBytes,
            errorMessage = null,
            updatedAtEpochMs = now,
        )
    }

    fun paused(now: Long = updatedAtEpochMs) =
        copy(status = DownloadStatus.Paused, errorMessage = null, updatedAtEpochMs = now)

    fun resumed(now: Long) =
        copy(status = DownloadStatus.Downloading, errorMessage = null, localFileUri = null, updatedAtEpochMs = now)

    fun failed(message: String, now: Long) =
        copy(status = DownloadStatus.Failed, errorMessage = message, updatedAtEpochMs = now)
}

fun downloadContentKey(
    parentMetaId: String,
    seasonNumber: Int?,
    episodeNumber: Int?,
): String = if (seasonNumber != null && episodeNumber != null) {
    "${parentMetaId.trim()}|$seasonNumber|$episodeNumber"
} else {
    "${parentMetaId.trim()}|movie"
}

fun downloadFileName(
    title: String,
    seasonNumber: Int?,
    episodeNumber: Int?,
    episodeTitle: String?,
    fallbackTitle: String,
    sourceUrl: String,
    sourceFileName: String?,
    downloadId: String,
): String {
    val baseTitle = if (seasonNumber != null && episodeNumber != null) {
        buildString {
            append(title)
            append(" S")
            append(seasonNumber.toString().padStart(2, '0'))
            append('E')
            append(episodeNumber.toString().padStart(2, '0'))
            if (!episodeTitle.isNullOrBlank()) {
                append(' ')
                append(episodeTitle)
            }
        }
    } else {
        title.ifBlank { fallbackTitle }
    }

    val extension = sourceUrl.fileExtensionFromUrl()
        ?: sourceFileName?.fileExtensionFromUrl()
        ?: "mp4"
    return buildString {
        append(baseTitle.sanitizeFileName().ifBlank { "download" }.take(92))
        append('_')
        append(downloadId)
        append('.')
        append(extension)
    }
}

private fun String.sanitizeFileName(): String =
    trim().replace(Regex("[^A-Za-z0-9._ -]"), "_")

private fun String.fileExtensionFromUrl(): String? {
    val withoutQuery = substringBefore('?').substringBefore('#')
    val suffix = withoutQuery.substringAfterLast('.', missingDelimiterValue = "")
        .lowercase()
        .trim()

    return suffix.takeIf { it.length in 2..5 && it.all(Char::isLetterOrDigit) }
}

fun String.isSupportedDownloadUrl(): Boolean {
    val normalized = trim().lowercase()
    if (normalized.startsWith("magnet:")) return false
    if (normalized.endsWith(".m3u8") || normalized.contains(".m3u8?")) return false
    if (normalized.endsWith(".mpd") || normalized.contains(".mpd?")) return false
    if (normalized.endsWith(".torrent") || normalized.contains(".torrent?")) return false
    return normalized.startsWith("http://") || normalized.startsWith("https://")
}
