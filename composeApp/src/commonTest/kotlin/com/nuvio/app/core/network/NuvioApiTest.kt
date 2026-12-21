package com.nuvio.app.core.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class NuvioApiTest {
    private val server = ServerConfiguration(
        backendUrl = "https://api.example.test/base",
        publishableKey = "",
        capabilities = ServerCapabilities(true, true),
        isCustom = true,
        discoveryVersion = 2,
        apiVersion = "v1",
    )

    @Test
    fun publicCallsOmitCredentialsAndKeepTheServerPath() = runTest {
        val http = HttpClient(MockEngine { request ->
            assertEquals("https://api.example.test/base/v1/health", request.url.toString())
            assertNull(request.headers[HttpHeaders.Authorization])
            assertNull(request.headers["apikey"])
            respond("ok")
        })
        try {
            val api = NuvioApiClient(http) { _, _ -> error("No session required") }
            assertEquals("ok", api.request("GET", "/v1/health", authenticated = false, server = server))
            assertFailsWith<IllegalArgumentException> {
                api.request("GET", "/v1/health", authenticated = false, server = server.copy(discoveryVersion = 1))
            }
        } finally {
            http.close()
        }
    }

    @Test
    fun refreshesOnceForExpiredAccessButDoesNotReplayAnIncorrectPin() = runTest {
        val requests = mutableListOf<HttpRequestData>()
        val http = HttpClient(MockEngine { request ->
            requests += request
            when (requests.size) {
                1 -> respond("""{"message":"invalid or expired access token"}""", HttpStatusCode.Unauthorized)
                2 -> respond("[]")
                else -> respond("""{"message":"incorrect PIN"}""", HttpStatusCode.Unauthorized)
            }
        })
        try {
            val api = NuvioApiClient(http) { target, rejected ->
                assertEquals(server, target)
                if (rejected == null) "initial" else "refreshed"
            }
            assertEquals("[]", api.request("GET", "/v1/profiles", server = server))
            val failure = assertFailsWith<NuvioApiException> {
                api.request("POST", "/v1/profiles/1/pin/clear", server = server)
            }
            assertEquals(401, failure.status)
            assertEquals("incorrect PIN", failure.message)
            assertEquals(listOf("Bearer initial", "Bearer refreshed", "Bearer initial"),
                requests.map { it.headers[HttpHeaders.Authorization] })
        } finally {
            http.close()
        }
    }

    @Test
    fun authenticatedRequestsNeverFollowRedirects() = runTest {
        var calls = 0
        val http = HttpClient(MockEngine {
            calls++
            respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "https://other.example.test"))
        }) { followRedirects = false }
        try {
            val failure = assertFailsWith<NuvioApiException> {
                NuvioApiClient(http) { _, _ -> "session" }.request("GET", "/v1/profiles", server = server)
            }
            assertEquals(302, failure.status)
            assertEquals(1, calls)
        } finally {
            http.close()
        }
    }
}
