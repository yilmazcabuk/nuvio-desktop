package com.nuvio.app.features.downloads

/** Range responses have different requirements when the whole file must be verifiable. */
fun shouldRestartRangedDownload(status: Int, offset: Long, range: DownloadRange?): Boolean =
    status == 416 || (status == 206 && range?.start != offset)

fun DownloadRange?.fullResponseEndExclusive(): Long? =
    this?.takeIf { it.start == 0L && it.total != null }?.let { it.end + 1L }

fun resumeValidatedDownload(
    status: Int,
    offset: Long,
    range: DownloadRange?,
    contentLength: Long?,
): DownloadResume? {
    if (status == 206 && range?.start != offset) return null
    val start = if (status == 206) offset else 0L
    return DownloadResume(start, range?.total ?: contentLength?.takeIf { it >= 0L }?.let { start + it })
}

fun downloadValidator(entityTag: String?, lastModified: String?): String? =
    entityTag?.takeUnless { it.startsWith("W/") } ?: lastModified

fun shouldRetryScheduledDownload(retries: Int, status: Int?, failedIo: Boolean): Boolean =
    retries < 4 && (status?.let(::isTransientDownloadStatus) ?: failedIo)

fun DownloadEntry.isDownloading(): Boolean = status == DownloadStatus.Downloading

fun List<DownloadEntry>.hasNewlyCompleted(previous: List<DownloadEntry>): Boolean {
    val prior = previous.associate { it.id to it.status }
    return any { item ->
        item.status == DownloadStatus.Completed && prior[item.id]?.let { it != DownloadStatus.Completed } == true
    }
}

/** Report the first and final updates even for a short transfer. */
class DownloadProgressWindow {
    private var lastBytes = -1L
    private var lastTime = 0.0

    fun shouldReport(bytes: Long, total: Long?, seconds: Double): Boolean {
        val reachedEnd = total != null && bytes >= total
        if (lastBytes >= 0L && !reachedEnd && bytes - lastBytes < 512L * 1024L && seconds - lastTime < 0.5) {
            return false
        }
        lastBytes = bytes
        lastTime = seconds
        return true
    }
}
