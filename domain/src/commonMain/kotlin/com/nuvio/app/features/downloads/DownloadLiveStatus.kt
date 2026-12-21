package com.nuvio.app.features.downloads

fun <T : DownloadEntry> List<T>.primaryDownload(): T? =
    asSequence()
        .filter { it.status != DownloadStatus.Completed }
        .minWithOrNull(compareBy<T> { statusPriority(it.status) }.thenByDescending { it.updatedAtEpochMs })

private fun statusPriority(status: DownloadStatus): Int = when (status) {
    DownloadStatus.Downloading -> 0
    DownloadStatus.Paused -> 1
    DownloadStatus.Failed -> 2
    DownloadStatus.Completed -> 3
}

fun downloadProgressPercent(item: DownloadEntry): Int {
    val total = item.totalBytes?.takeIf { it > 0L } ?: return -1
    return ((item.downloadedBytes.toDouble() / total.toDouble()) * 100.0)
        .toInt()
        .coerceIn(0, 100)
}
