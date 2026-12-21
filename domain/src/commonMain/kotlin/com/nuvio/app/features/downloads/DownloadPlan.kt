package com.nuvio.app.features.downloads

import com.nuvio.app.features.p2p.buildP2pMagnetUri
import com.nuvio.app.features.streams.StreamItem

data class DownloadTorrentSource(
    val infoHash: String,
    val fileIdx: Int? = null,
    val filename: String? = null,
    val trackers: List<String> = emptyList(),
)

enum class DownloadEnqueueResult {
    Started,
    Replaced,
    MissingUrl,
    UnsupportedFormat,
    P2pDisabled,
}

sealed interface DownloadPlan {
    data class Source(val url: String, val torrent: DownloadTorrentSource?) : DownloadPlan
    data class Rejected(val reason: DownloadEnqueueResult) : DownloadPlan
}

fun StreamItem.planDownload(p2pVisible: Boolean, p2pEnabled: () -> Boolean): DownloadPlan {
    val directUrl = playableDirectUrl
        ?.trim()
        ?.takeIf { it.isNotBlank() }
    val torrentSource = if (directUrl == null) {
        val infoHash = p2pInfoHash ?: return DownloadPlan.Rejected(DownloadEnqueueResult.MissingUrl)
        if (!p2pVisible) {
            return DownloadPlan.Rejected(DownloadEnqueueResult.UnsupportedFormat)
        }
        if (!p2pEnabled()) {
            return DownloadPlan.Rejected(DownloadEnqueueResult.P2pDisabled)
        }
        DownloadTorrentSource(
            infoHash = infoHash,
            fileIdx = p2pFileIdx,
            filename = behaviorHints.filename,
            trackers = p2pTrackers,
        )
    } else {
        null
    }
    val sourceUrl = directUrl
        ?: torrentSource?.let { buildP2pMagnetUri(it.infoHash, it.trackers) }
        ?: return DownloadPlan.Rejected(DownloadEnqueueResult.MissingUrl)

    // A ClearKey file would be stored encrypted, with no keys to play it back.
    if ((torrentSource == null && !sourceUrl.isSupportedDownloadUrl()) || behaviorHints.clearKeys != null) {
        return DownloadPlan.Rejected(DownloadEnqueueResult.UnsupportedFormat)
    }

    return DownloadPlan.Source(sourceUrl, torrentSource)
}

fun sanitizeDownloadRequestHeaders(headers: Map<String, String>?): Map<String, String> =
    headers
        .orEmpty()
        .mapNotNull { (key, value) ->
            val normalizedKey = key.trim()
            val normalizedValue = value.trim()
            if (
                normalizedKey.isBlank() ||
                normalizedValue.isBlank() ||
                normalizedKey.equals("Accept-Encoding", ignoreCase = true) ||
                normalizedKey.equals("Range", ignoreCase = true)
            ) {
                null
            } else {
                normalizedKey to normalizedValue
            }
        }
        .toMap()

fun sanitizeDownloadResponseHeaders(headers: Map<String, String>?): Map<String, String> =
    headers
        .orEmpty()
        .mapNotNull { (key, value) ->
            val normalizedKey = key.trim()
            val normalizedValue = value.trim()
            if (normalizedKey.isBlank() || normalizedValue.isBlank()) {
                null
            } else {
                normalizedKey to normalizedValue
            }
        }
        .toMap()
