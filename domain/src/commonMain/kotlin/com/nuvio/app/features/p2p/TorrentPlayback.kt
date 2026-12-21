package com.nuvio.app.features.p2p

enum class P2pTorrentProfile {
    SOFT,
    BALANCED,
    FAST,
}

enum class P2pCacheSize(val bytes: Long) {
    MEMORY_ONLY(0L),
    NONE(0L),
    GB_2(2L * 1024L * 1024L * 1024L),
    GB_5(5L * 1024L * 1024L * 1024L),
    GB_10(10L * 1024L * 1024L * 1024L),
}

private const val MiB = 1024L * 1024L
const val MinP2pMemoryStorageBytes = 128L * MiB
const val MaxP2pMemoryStorageBytes = 512L * MiB

fun p2pMemoryStorageCapacityBytes(totalMemoryBytes: Long, lowRamDevice: Boolean): Long =
    if (lowRamDevice) {
        MinP2pMemoryStorageBytes
    } else {
        (totalMemoryBytes / 8).coerceIn(MinP2pMemoryStorageBytes, MaxP2pMemoryStorageBytes)
    }

data class P2pStreamRequest(
    val infoHash: String,
    val fileIdx: Int?,
    val filename: String? = null,
    val trackers: List<String> = emptyList(),
)

fun canonicalP2pInfoHash(infoHash: String): String {
    val canonical = infoHash.trim().lowercase()
    require((canonical.length == 40 || canonical.length == 64) &&
        canonical.all { it in '0'..'9' || it in 'a'..'f' }) {
        "Torrent info hash must be 40 or 64 hexadecimal characters"
    }
    return canonical
}

fun buildP2pMagnetUri(infoHash: String, trackers: List<String>): String {
    val canonicalHash = canonicalP2pInfoHash(infoHash)
    val topic = if (canonicalHash.length == 40) {
        "urn:btih:$canonicalHash"
    } else {
        "urn:btmh:1220$canonicalHash"
    }
    val trackerParameters = trackers.filter(String::isNotBlank).distinct().joinToString("") { tracker ->
        "&tr=${tracker.encodeP2pQueryValue()}"
    }
    return "magnet:?xt=$topic$trackerParameters"
}

private fun String.encodeP2pQueryValue(): String = buildString {
    for (byte in this@encodeP2pQueryValue.encodeToByteArray()) {
        val value = byte.toInt() and 0xff
        if ((value in 'a'.code..'z'.code) ||
            (value in 'A'.code..'Z'.code) ||
            (value in '0'.code..'9'.code) ||
            value == '-'.code || value == '.'.code || value == '_'.code || value == '~'.code) {
            append(value.toChar())
        } else {
            append('%')
            append(HEX_DIGITS[value ushr 4])
            append(HEX_DIGITS[value and 0x0f])
        }
    }
}

private const val HEX_DIGITS = "0123456789ABCDEF"

sealed class P2pStreamingState {
    data object Idle : P2pStreamingState()

    data class Connecting(
        val phase: String = "starting_engine",
        val downloadSpeed: Long = 0L,
        val uploadSpeed: Long = 0L,
        val peers: Int = 0,
        val seeds: Int = 0,
    ) : P2pStreamingState()

    data class Streaming(
        val localUrl: String,
        val downloadSpeed: Long,
        val uploadSpeed: Long,
        val peers: Int,
        val seeds: Int,
        val bufferProgress: Float,
        val totalProgress: Float,
        val downloadedBytes: Long = 0L,
        val verifiedBytes: Long = 0L,
        val deliveredBytes: Long = 0L,
    ) : P2pStreamingState()

    data class Error(val message: String) : P2pStreamingState()
}

class P2pStreamingException(message: String) : Exception(message)

data class P2pDownloadStream(
    val id: String,
    val url: String,
)

data class P2pDownloadStreamStats(
    val connectedPeers: Int,
    val connectedSeeds: Int,
    val downloadRateBytesPerSecond: Long,
)
