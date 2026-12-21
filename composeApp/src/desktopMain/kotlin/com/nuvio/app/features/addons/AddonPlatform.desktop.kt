package com.nuvio.app.features.addons

import com.nuvio.app.core.network.DesktopIPv4FirstDns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import java.util.concurrent.TimeUnit

internal val desktopHttpClient = OkHttpClient.Builder()
    .dns(DesktopIPv4FirstDns())
    .connectTimeout(60, TimeUnit.SECONDS)
    .readTimeout(60, TimeUnit.SECONDS)
    .writeTimeout(60, TimeUnit.SECONDS)
    .followRedirects(true)
    .followSslRedirects(true)
    .build()

internal actual suspend fun executeTextRequest(
    url: String,
    headers: Map<String, String>,
    body: String?,
): String = withContext(Dispatchers.IO) {
    val request = buildAddonRequest(
        method = if (body == null) "GET" else "POST",
        url = url.encodeUnsafeHttpUrlCharacters(),
        headers = addonJsonHeaders(body) + headers,
        body = body.orEmpty(),
        skipBlankHeaders = true,
    )
    desktopHttpClient.newCall(request).execute().use { response ->
        checkedAddonText(response.code, readResponseBody(response.body))
    }
}

actual suspend fun httpRequestRaw(
    method: String,
    url: String,
    headers: Map<String, String>,
    body: String,
    followRedirects: Boolean,
    maxResponseBodyBytes: Int,
    bodyBytes: ByteArray?,
): RawHttpResponse = withContext(Dispatchers.IO) {
    val client = if (followRedirects) {
        desktopHttpClient
    } else {
        desktopHttpClient.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }
    val request = buildAddonRequest(
        method.trim().ifBlank { "GET" }, url.encodeUnsafeHttpUrlCharacters(), headers, body, bodyBytes,
        skipBlankHeaders = true,
    )

    client.newCall(request).execute().use { response ->
        RawHttpResponse(
            status = response.code,
            statusText = response.message,
            url = response.request.url.toString(),
            body = readResponseBodyLimited(response.body, maxResponseBodyBytes),
            headers = response.headers.toMultimap().mapValues { (_, values) ->
                values.joinToString(",")
            }.mapKeys { (name, _) ->
                name.lowercase()
            },
        )
    }
}

private fun readResponseBody(body: ResponseBody?): String {
    if (body == null) return ""
    val bytes = body.bytes()
    return runCatching {
        val charset = body.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
        String(bytes, charset)
    }.getOrElse {
        String(bytes, Charsets.UTF_8)
    }
}
