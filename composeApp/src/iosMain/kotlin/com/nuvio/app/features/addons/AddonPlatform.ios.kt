package com.nuvio.app.features.addons

import com.nuvio.app.core.build.AppVersionConfig
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod

private val addonHttpClient = HttpClient(Darwin) {
    install(HttpTimeout) {
        requestTimeoutMillis = 60_000
        connectTimeoutMillis = 60_000
        socketTimeoutMillis = 60_000
    }
    expectSuccess = false
    defaultRequest {
        // Ktor otherwise sends its own `ktor-client` User-Agent; add-ons use
        // the Nuvio identity to decide which stream variants a client can play.
        header(HttpHeaders.UserAgent, "Nuvio/${AppVersionConfig.VERSION_NAME.ifBlank { "dev" }}")
    }
}

internal actual suspend fun executeTextRequest(
    url: String,
    headers: Map<String, String>,
    body: String?,
): String {
    val payload = body
    val extraHeaders = headers
    val response = addonHttpClient.request(url) {
        method = if (payload == null) HttpMethod.Get else HttpMethod.Post
        addonJsonHeaders(payload).forEach { (key, value) -> header(key, value) }
        extraHeaders.forEach { (key, value) -> header(key, value) }
        if (payload != null) setBody(payload)
    }
    return checkedAddonText(response.status.value, response.bodyAsText())
}

actual suspend fun httpRequestRaw(
    method: String,
    url: String,
    headers: Map<String, String>,
    body: String,
    followRedirects: Boolean,
    maxResponseBodyBytes: Int,
    bodyBytes: ByteArray?,
): RawHttpResponse =
    addonHttpClient
        .request {
            url(url)
            this.method = HttpMethod.parse(method.uppercase())
            headers.forEach { (key, value) ->
                header(key, value)
            }
            if (this.method == HttpMethod.Post || this.method == HttpMethod.Put || this.method == HttpMethod.Patch) {
                setBody(bodyBytes ?: body)
            }
        }
        .let { response ->
            val receivedBytes = response.body<ByteArray>()
            val limitedBytes = receivedBytes.copyOf(minOf(receivedBytes.size, maxResponseBodyBytes.coerceAtLeast(0)))
            val decoded = limitedBytes.decodeToString()
            RawHttpResponse(
                status = response.status.value,
                statusText = response.status.description,
                url = response.call.request.url.toString(),
                body = if (receivedBytes.size > limitedBytes.size) "$decoded\n...[truncated]" else decoded,
                bodyBytes = limitedBytes,
                headers = response.headers.entries().associate { (name, values) ->
                    name.lowercase() to values.joinToString(",")
                },
            )
        }
