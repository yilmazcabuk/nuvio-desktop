package com.nuvio.app.core.network

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ServerDiscoveryTest {
    private val url = "http://localhost:8080/.well-known/nuvio"
    private val document = """
        {
          "version":2, "service":"nuvio", "api_version":"v1", "self_hosted":true,
          "backend_url":"http://localhost:8080",
          "capabilities":{
            "email_password_auth":true, "tv_login":true, "signup_enabled":true,
            "watch_party":true, "voice_chat":true
          }
        }
    """.trimIndent()

    @Test
    fun discoversNuvioApiWithoutAPublishableKey() {
        assertEquals(url, ServerDiscoveryPolicy.discoveryUrl("http://localhost:8080/"))
        val server = ServerDiscoveryPolicy.parse(url, document)
        assertTrue(server.isNuvioApi)
        assertTrue(server.isCustom)
        assertEquals(url, server.discoveryUrl)
        assertEquals("http://localhost:8080", server.backendUrl)
        assertEquals("", server.publishableKey)
        assertEquals(2, server.discoveryVersion)
        assertEquals("v1", server.apiVersion)
        assertEquals(ServerCapabilities(true, true, true, signupEnabled = true, voiceChat = true), server.capabilities)

        val closedSignup = ServerDiscoveryPolicy.parse(url, document.replace("\"signup_enabled\":true", "\"signup_enabled\":false"))
        assertFalse(closedSignup.capabilities.signupEnabled)
    }

    @Test
    fun normalizesDiscoveryPathsAndRejectsInvalidBackendOrigins() {
        assertEquals(url, ServerDiscoveryPolicy.discoveryUrl("$url/"))
        assertEquals("http://[::1]:8080/.well-known/nuvio", ServerDiscoveryPolicy.discoveryUrl("http://[::1]:8080"))
        for (badUrl in listOf("", "/relative", "ftp://localhost", "http://user@host", "http://localhost/?secret=1")) {
            assertFailure(ServerDiscoveryFailure.MissingConfiguration, document.replace("http://localhost:8080", badUrl))
        }
    }

    @Test
    fun rejectsUnknownProtocolsAndMissingOrUnsupportedApiVersions() {
        assertFailure(ServerDiscoveryFailure.UnsupportedVersion, document.replace("\"version\":2", "\"version\":3"))
        assertFailure(ServerDiscoveryFailure.UnsupportedVersion, document.replace("\"api_version\":\"v1\",", ""))
        assertFailure(ServerDiscoveryFailure.UnsupportedVersion, document.replace("\"v1\"", "\"v2\""))
    }

    @Test
    fun stillRequiresSelfHostedEmailPasswordAuthentication() {
        assertFailure(ServerDiscoveryFailure.NotSelfHosted, document.replace("\"self_hosted\":true", "\"self_hosted\":false"))
        assertFailure(
            ServerDiscoveryFailure.UnsupportedAuthentication,
            document.replace("\"email_password_auth\":true", "\"email_password_auth\":false"),
        )
    }

    @Test
    fun legacyServersStillRequireAPublishableKey() {
        val legacy = """
            {
              "version":1, "service":"nuvio", "self_hosted":true,
              "backend_url":"https://server.example/", "publishable_key":" public-key ",
              "capabilities":{"email_password_auth":true}
            }
        """.trimIndent()
        val server = ServerDiscoveryPolicy.parse(url, legacy)
        assertFalse(server.isNuvioApi)
        assertEquals(1, server.discoveryVersion)
        assertNull(server.apiVersion)
        assertEquals("public-key", server.publishableKey)
        assertEquals("https://server.example", server.backendUrl)
        assertEquals(ServerCapabilities(emailPasswordAuth = true, tvLogin = false), server.capabilities)
        assertFailure(ServerDiscoveryFailure.MissingConfiguration, legacy.replace("public-key", ""))
        assertFailure(ServerDiscoveryFailure.MissingConfiguration, legacy.replace("\"publishable_key\":\" public-key \",", ""))
    }

    private fun assertFailure(expected: ServerDiscoveryFailure, value: String) {
        val exception = assertFailsWith<ServerDiscoveryException> { ServerDiscoveryPolicy.parse(url, value) }
        assertEquals(expected, exception.failure)
    }
}
