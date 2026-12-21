package com.nuvio.app.core.network

import com.nuvio.app.core.auth.NuvioSession
import com.nuvio.app.core.build.AppVersionConfig
import io.ktor.client.HttpClient
import io.ktor.client.request.accept
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.prepareRequest
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.contentLength
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal class NuvioApiException(val status: Int, message: String) : Exception(message)

/** Discovery v2 advertises the native v1 HTTP API. It never accepts a Supabase key. */
internal object NuvioApi : NuvioApiClient(createApiHttpClient(), NuvioSession::accessToken) {
    val isActive: Boolean get() = ServerConfigurationRepository.active.value.isNuvioApi
}

internal open class NuvioApiClient(
    private val client: HttpClient,
    private val accessToken: suspend (ServerConfiguration, String?) -> String,
) {
    suspend fun request(
        method: String,
        path: String,
        body: JsonElement? = null,
        authenticated: Boolean = true,
        server: ServerConfiguration = ServerConfigurationRepository.active.value,
        bearer: String? = null,
    ): String {
        require(server.isNuvioApi && path.startsWith("/v1/"))
        require(!authenticated || bearer == null)
        val token = if (authenticated) accessToken(server, null) else bearer
        val response = send(server, method, path, body, token)
        // A wrong profile PIN or password can also produce a 401. Only retry rejected
        // access tokens, and keep the retry bound to the original server and session.
        if (authenticated && response.status == 401 && response.error == "invalid or expired access token") {
            return send(server, method, path, body, accessToken(server, token)).checkedBody()
        }
        return response.checkedBody()
    }

    private suspend fun send(
        server: ServerConfiguration,
        method: String,
        path: String,
        body: JsonElement?,
        token: String?,
    ): ApiResponse = try {
        client.prepareRequest(server.backendUrl + path) {
            this.method = HttpMethod.parse(method)
            accept(ContentType.Application.Json)
            headers.append(HttpHeaders.UserAgent, "Nuvio/${AppVersionConfig.VERSION_NAME}")
            if (token != null) bearerAuth(token)
            if (body != null) {
                contentType(ContentType.Application.Json)
                setBody(body.toString())
            }
        }.execute { response ->
            val text = readBoundedResponseBody(response.bodyAsChannel(), response.contentLength())
            val error = if (response.status.isSuccess()) null else {
                runCatching { Json.parseToJsonElement(text).jsonObject["message"]?.jsonPrimitive?.content }
                    .getOrNull()?.take(256) ?: "Nuvio API returned HTTP ${response.status.value}"
            }
            ApiResponse(response.status.value, text, error)
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // Transport exceptions can include login codes in query strings.
        throw NuvioApiException(0, "Unable to reach the Nuvio API")
    }

    private class ApiResponse(val status: Int, val body: String, val error: String?) {
        fun checkedBody(): String = if (error == null) body else throw NuvioApiException(status, error)
    }
}
