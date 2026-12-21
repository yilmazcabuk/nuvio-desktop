package com.nuvio.app.features.downloads

interface DownloadEntry {
    val id: String
    val videoId: String
    val parentMetaId: String
    val title: String
    val seasonNumber: Int?
    val episodeNumber: Int?
    val episodeTitle: String?
    val status: DownloadStatus
    val downloadedBytes: Long
    val totalBytes: Long?
    val localFileUri: String?
    val updatedAtEpochMs: Long

    val isEpisode: Boolean
        get() = seasonNumber != null && episodeNumber != null

    val isPlayable: Boolean
        get() = status == DownloadStatus.Completed && !localFileUri.isNullOrBlank()

    val progressFraction: Float
        get() {
            val total = totalBytes?.takeIf { it > 0L } ?: return 0f
            return (downloadedBytes.toDouble() / total.toDouble())
                .toFloat()
                .coerceIn(0f, 1f)
        }

    val logicalContentKey: String
        get() = downloadContentKey(parentMetaId, seasonNumber, episodeNumber)
}

fun <T : DownloadEntry> List<T>.playableDownload(
    videoId: String?,
    parentMetaId: String? = null,
    seasonNumber: Int? = null,
    episodeNumber: Int? = null,
    playable: (T) -> Boolean,
): T? {
    val video = videoId?.trim().orEmpty()
    if (video.isNotBlank()) firstOrNull { it.videoId == video && playable(it) }?.let { return it }
    val parent = parentMetaId?.trim() ?: return null
    val episode = seasonNumber != null && episodeNumber != null
    return firstOrNull {
        it.parentMetaId == parent &&
            it.seasonNumber == (if (episode) seasonNumber else null) &&
            it.episodeNumber == (if (episode) episodeNumber else null) &&
            playable(it)
    }
}

fun <T : DownloadEntry> List<T>.sortedForSeriesDownloads(): List<T> =
    sortedWith(downloadSeriesEpisodeComparator)

private val downloadSeriesEpisodeComparator: Comparator<DownloadEntry> =
    compareBy<DownloadEntry> { it.seasonNumber ?: Int.MAX_VALUE }
        .thenBy { it.episodeNumber ?: Int.MAX_VALUE }
        .thenBy { it.episodeTitle?.trim().orEmpty().lowercase() }
        .thenBy { it.title.trim().lowercase() }
        .thenBy { it.id }

class DownloadSpeedTracker(val speeds: MutableMap<String, Long> = mutableMapOf()) {
    private val samples = mutableMapOf<String, Sample>()

    fun update(items: List<DownloadEntry>) {
        val downloading = items.filter { it.status == DownloadStatus.Downloading }
        downloading.forEach { item ->
            val previous = samples.put(item.id, Sample(item.downloadedBytes, item.updatedAtEpochMs)) ?: return@forEach
            val elapsedMs = item.updatedAtEpochMs - previous.atEpochMs
            val receivedBytes = item.downloadedBytes - previous.bytes
            if (elapsedMs <= 0L || receivedBytes < 0L) return@forEach
            val bytesPerSecond = receivedBytes * 1_000L / elapsedMs
            val current = speeds[item.id]
            speeds[item.id] = if (current == null) bytesPerSecond else (current * 7L + bytesPerSecond * 3L) / 10L
        }
        val downloadingIds = downloading.mapTo(mutableSetOf()) { it.id }
        samples.keys.retainAll(downloadingIds)
        speeds.keys.filterNot { it in downloadingIds }.forEach(speeds::remove)
    }

    private data class Sample(val bytes: Long, val atEpochMs: Long)
}
