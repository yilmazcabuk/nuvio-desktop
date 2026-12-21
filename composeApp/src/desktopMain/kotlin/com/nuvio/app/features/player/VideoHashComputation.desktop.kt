package com.nuvio.app.features.player

import com.nuvio.app.features.addons.desktopHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.util.concurrent.TimeUnit

private val hashClient = desktopHttpClient.newBuilder()
    .connectTimeout(5, TimeUnit.SECONDS)
    .readTimeout(5, TimeUnit.SECONDS)
    .build()

internal actual suspend fun computeVideoHash(
    url: String,
    headers: Map<String, String>,
): Pair<String, Long>? = withContext(Dispatchers.IO) {
    runCatching {
        readVideoHash(contentLength(url, headers)) { offset, length ->
            readChunk(url, headers, offset, length)
        }
    }.getOrNull()
}

private fun Request.Builder.withHeaders(headers: Map<String, String>): Request.Builder {
    headers.forEach { (name, value) -> header(name, value) }
    return this
}

private fun contentLength(url: String, headers: Map<String, String>): Long? {
    val request = Request.Builder().url(url).head().withHeaders(headers).build()
    hashClient.newCall(request).execute().use { response ->
        if (!response.isSuccessful) return null
        if (response.header("Accept-Ranges").equals("none", ignoreCase = true)) return null
        return response.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0 }
    }
}

private fun readChunk(url: String, headers: Map<String, String>, offset: Long, length: Int): ByteArray? {
    val request = Request.Builder()
        .url(url)
        .withHeaders(headers)
        .header("Range", "bytes=$offset-${offset + length - 1}")
        .build()
    hashClient.newCall(request).execute().use { response ->
        if (response.code != 206) return null
        return response.body?.byteStream()?.readNBytes(length)
    }
}
