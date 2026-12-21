package com.nuvio.app.features.player

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val CONNECT_TIMEOUT_MS = 5_000
private const val READ_TIMEOUT_MS = 5_000

internal actual suspend fun computeVideoHash(
    url: String,
    headers: Map<String, String>,
): Pair<String, Long>? = withContext(Dispatchers.IO) {
    try {
        readVideoHash(getContentLength(url, headers)) { offset, length ->
            readChunk(url, headers, offset, length)
        }
    } catch (_: Exception) {
        null
    }
}

private fun getContentLength(url: String, headers: Map<String, String>): Long? {
    val connection = PlayerPlaybackNetworking.openConnection(
        url = url,
        headers = headers,
        method = "HEAD",
        connectTimeoutMs = CONNECT_TIMEOUT_MS,
        readTimeoutMs = READ_TIMEOUT_MS,
    )
    return try {
        val code = connection.responseCode
        if (code !in 200..299) return null
        val acceptRanges = connection.getHeaderField("Accept-Ranges")
        if (acceptRanges.equals("none", ignoreCase = true)) return null
        val len = connection.getHeaderField("Content-Length")?.toLongOrNull()
            ?: connection.contentLengthLong.takeIf { it >= 0L }
        if (len != null && len > 0) len else null
    } catch (_: Exception) {
        null
    } finally {
        connection.disconnect()
    }
}

private fun readChunk(
    url: String,
    headers: Map<String, String>,
    offset: Long,
    length: Int,
): ByteArray? {
    val connection = PlayerPlaybackNetworking.openConnection(
        url = url,
        headers = headers,
        method = "GET",
        connectTimeoutMs = CONNECT_TIMEOUT_MS,
        readTimeoutMs = READ_TIMEOUT_MS,
        range = "bytes=$offset-${offset + length - 1}",
    )
    return try {
        val code = connection.responseCode
        if (code != 206) return null
        val stream = connection.inputStream ?: return null
        val buffer = ByteArray(length)
        var read = 0
        while (read < length) {
            val count = stream.read(buffer, read, length - read)
            if (count <= 0) return null
            read += count
        }
        buffer
    } finally {
        connection.disconnect()
    }
}
