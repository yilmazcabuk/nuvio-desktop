package com.nuvio.app.features.trailer

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

internal suspend fun OkHttpClient.requestTrailer(
    url: String,
    method: String,
    headers: Map<String, String>,
    body: String?,
    timeoutMillis: Long,
): TrailerRequestResponse = withContext(Dispatchers.IO) {
    val requestBuilder = Request.Builder()
        .url(url)
        .headers(trailerHeaders(headers))

    when (method.uppercase()) {
        "POST" -> requestBuilder.post((body ?: "").toRequestBody())
        "PUT" -> requestBuilder.put((body ?: "").toRequestBody())
        "DELETE" -> requestBuilder.delete()
        else -> requestBuilder.get()
    }

    newBuilder()
        .connectTimeout(timeoutMillis, TimeUnit.MILLISECONDS)
        .readTimeout(timeoutMillis, TimeUnit.MILLISECONDS)
        .writeTimeout(timeoutMillis, TimeUnit.MILLISECONDS)
        .build()
        .newCall(requestBuilder.build())
        .execute().use { response ->
            TrailerRequestResponse(
                ok = response.isSuccessful,
                status = response.code,
                statusText = response.message,
                url = response.request.url.toString(),
                body = response.body?.string().orEmpty(),
            )
        }
}

internal fun trailerHeaders(source: Map<String, String>): Headers {
    val headers = Headers.Builder()
    source.forEach { (name, value) ->
        if (!name.equals("Accept-Encoding", ignoreCase = true)) {
            headers.add(name, value)
        }
    }
    if (source.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
        headers.add("User-Agent", TrailerExtractionPlatform.defaultHeaders.getValue("user-agent"))
    }
    return headers.build()
}
