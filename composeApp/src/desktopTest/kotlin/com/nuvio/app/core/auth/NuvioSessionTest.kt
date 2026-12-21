package com.nuvio.app.core.auth

import com.nuvio.app.core.network.ServerCapabilities
import com.nuvio.app.core.network.ServerConfiguration
import com.nuvio.app.core.network.ServerConfigurationRepository
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class NuvioSessionTest {
    @Test
    fun loginRestoreAndConcurrentRejectionRotateOnceAndStayBoundToTheServer() = withLocalApi { server, requests ->
        AuthRepository.signInWithEmail("user@example.test", "local-test-password").getOrThrow()
        assertEquals("user-id", AuthRepository.state.value.userId)
        assertEquals("access-1", nuvioSession.accessToken(server))
        val login = requests.single()
        assertEquals("/v1/auth/login", login.path)
        assertEquals("user@example.test", login.body.getValue("email").jsonPrimitive.content)
        assertEquals("Nuvio Desktop", login.body.getValue("device").jsonObject.getValue("client_name").jsonPrimitive.content)
        val stored = requireNotNull(AuthStorage.loadNuvioSession(server.backendUrl))
        assertFalse("local-test-password" in stored)
        assertFalse("access-1" in stored)
        assertNull(AuthStorage.loadNuvioSession(server.backendUrl + "/elsewhere"))
        assertFailsWith<IllegalStateException> {
            nuvioSession.accessToken(server.copy(backendUrl = server.backendUrl + "/elsewhere"))
        }
        assertEquals("user-id", nuvioSession.restore(server)?.userId)
        assertEquals("access-2", nuvioSession.accessToken(server))
        coroutineScope {
            val retries = List(4) { async { nuvioSession.accessToken(server, rejectedToken = "access-2") } }
            assertEquals(List(4) { "access-3" }, retries.awaitAll())
        }
        nuvioSession.clear(server, revoke = true)
        assertNull(AuthStorage.loadNuvioSession(server.backendUrl))
        assertEquals(listOf("login", "refresh", "refresh", "logout"), requests.map { it.path.substringAfterLast('/') })
        assertEquals(
            listOf("refresh-1", "refresh-2", "refresh-3"),
            requests.drop(1).map { it.body.getValue("refresh_token").jsonPrimitive.content },
        )
        assertTrue(requests.none { it.hasCredentials })
    }

    @Test
    fun unavailableBackendKeepsCachedIdentityAndRetriesWithTheSameRefreshToken() = withLocalApi(
        temporarilyUnavailable = true,
    ) { server, requests ->
        AuthRepository.signInWithEmail("user@example.test", "local-test-password").getOrThrow()
        val stored = AuthStorage.loadNuvioSession(server.backendUrl)
        assertEquals("user-id", nuvioSession.restore(server)?.userId)
        assertEquals(stored, AuthStorage.loadNuvioSession(server.backendUrl))
        assertEquals("access-3", nuvioSession.accessToken(server))
        assertEquals(requests[1].body, requests[2].body)
        assertFailsWith<IllegalStateException> { nuvioSession.accessToken(server, "from-previous-login") }
    }

    @Test
    fun registrationAndServerSwitchUseOnlyTheSelectedApi() = withLocalApi { server, requests ->
        AuthRepository.signUpWithEmail("user@example.test", "local-test-password").getOrThrow()
        assertEquals("/v1/auth/signup", requests.single().path)
        assertTrue(DeviceSessionRegistration.registerIfAuthenticated(force = true))
        AuthRepository.prepareForServerSwitch().getOrThrow()
        assertEquals(AuthState.Unauthenticated, AuthRepository.state.value)
        assertNull(AuthStorage.loadNuvioSession(server.backendUrl))
        assertFailsWith<IllegalStateException> { nuvioSession.accessToken(server) }
    }

    @Test
    fun deviceLoginUsesTheServerNonceAndEntireCode() = withLocalApi { _, requests ->
        DeviceLinkAuthRepository.start()
        withTimeout(10_000) {
            val waiting = DeviceLinkAuthRepository.state.first { it is DeviceLinkAuthState.Waiting } as DeviceLinkAuthState.Waiting
            assertEquals("ABCD-2345", waiting.code)
            assertNull(waiting.verificationUrl)
            AuthRepository.state.first { it is AuthState.Authenticated }
        }
        assertEquals(
            listOf("/v1/auth/tv-login/start", "/v1/auth/tv-login/poll", "/v1/auth/tv-login/exchange"),
            requests.map { it.path },
        )
        assertEquals("code=ABCD-2345&device_nonce=server-nonce", requests[1].query)
        val exchange = requests.last().body
        assertEquals("server-nonce", exchange.getValue("device_nonce").jsonPrimitive.content)
        assertEquals("ABCD-2345", exchange.getValue("code").jsonPrimitive.content)
        assertTrue("device" in exchange)
    }

    private class Request(val path: String, val query: String?, rawBody: String, val hasCredentials: Boolean) {
        val body = Json.parseToJsonElement(rawBody.ifBlank { "{}" }).jsonObject
    }

    private fun withLocalApi(
        temporarilyUnavailable: Boolean = false,
        test: suspend (ServerConfiguration, List<Request>) -> Unit,
    ) = runBlocking {
        val original = ServerConfigurationRepository.active.value
        val requests = CopyOnWriteArrayList<Request>()
        val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val server = ServerConfiguration(
            backendUrl = "http://127.0.0.1:${http.address.port}",
            publishableKey = "",
            capabilities = ServerCapabilities(emailPasswordAuth = true, tvLogin = true),
            isCustom = true,
            discoveryVersion = 2,
            apiVersion = "v1",
        )
        http.createContext("/") { exchange ->
            exchange.use {
                val uri = it.requestURI
                requests.add(Request(
                    uri.path, uri.query, it.requestBody.bufferedReader().readText(),
                    it.requestHeaders.containsKey("Authorization") || it.requestHeaders.containsKey("apikey"),
                ))
                val n = requests.size
                if (temporarilyUnavailable && n == 2) {
                    it.sendResponseHeaders(503, -1)
                    return@use
                }
                val response = when (uri.path) {
                    "/v1/auth/tv-login/start" ->
                        """{"code":"ABCD-2345","device_nonce":"server-nonce","poll_interval_seconds":2}"""
                    "/v1/auth/tv-login/poll" -> """{"status":"approved"}"""
                    "/v1/auth/logout" -> ""
                    else -> """{
                        "access_token":"access-$n","refresh_token":"refresh-$n","expires_in":3600,
                        "user":{"id":"user-id","email":"user@example.test"},"token_type":"Bearer"
                    }"""
                }.encodeToByteArray()
                if (response.isEmpty()) {
                    it.sendResponseHeaders(204, -1)
                } else {
                    it.sendResponseHeaders(200, response.size.toLong())
                    it.responseBody.write(response)
                }
            }
        }
        http.start()
        try {
            check(ServerConfigurationRepository.saveCustom(server))
            test(server, requests)
        } finally {
            http.stop(0)
            if (ServerConfigurationRepository.active.value == server) AuthRepository.prepareForServerSwitch()
            if (original.isCustom) ServerConfigurationRepository.saveCustom(original)
            else ServerConfigurationRepository.useOfficial()
        }
    }
}
