package com.nuvio.app.features.addons

import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.network_empty_response_body
import nuvio.composeapp.generated.resources.network_request_failed_http
import org.jetbrains.compose.resources.getString

data class RawHttpResponse(
    val status: Int,
    val statusText: String,
    val url: String,
    val body: String,
    val headers: Map<String, String>,
    /** The response body before charset decoding. */
    val bodyBytes: ByteArray = body.encodeToByteArray(),
)

/** Default safety limit for generic and plugin-provided HTTP responses. */
internal const val DefaultRawHttpResponseMaxBytes = 1024 * 1024

suspend fun httpGetText(url: String): String = httpGetTextWithHeaders(url, emptyMap())

suspend fun httpPostJson(url: String, body: String): String = httpPostJsonWithHeaders(url, body, emptyMap())

suspend fun httpGetTextWithHeaders(url: String, headers: Map<String, String>): String =
    executeTextRequest(url, headers, body = null)

suspend fun httpPostJsonWithHeaders(url: String, body: String, headers: Map<String, String>): String =
    executeTextRequest(url, headers, body)

internal expect suspend fun executeTextRequest(url: String, headers: Map<String, String>, body: String?): String

internal suspend fun checkedAddonText(status: Int, payload: String): String {
    if (status !in 200..299) error(getString(Res.string.network_request_failed_http, status))
    if (payload.isBlank()) error(getString(Res.string.network_empty_response_body))
    return payload
}

internal fun addonJsonHeaders(body: String?): Map<String, String> = buildMap {
    put("Accept", "application/json")
    if (body != null) put("Content-Type", "application/json")
}

expect suspend fun httpRequestRaw(
    method: String,
    url: String,
    headers: Map<String, String>,
    body: String,
    followRedirects: Boolean = true,
    maxResponseBodyBytes: Int = DefaultRawHttpResponseMaxBytes,
    /** When present, sends these bytes verbatim instead of UTF-8 encoding [body]. */
    bodyBytes: ByteArray? = null,
): RawHttpResponse
