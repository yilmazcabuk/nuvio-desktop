package com.nuvio.app.core.network

import com.nuvio.app.core.storage.DesktopStorage
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ServerConfigurationStorageTest {
    @Test
    fun restoresServerProtocolAndCapabilitiesAfterRestart() = withStore { file ->
        val server = ServerConfiguration(
            backendUrl = "http://localhost:8080",
            publishableKey = "",
            capabilities = ServerCapabilities(true, true, true, signupEnabled = false, voiceChat = true),
            isCustom = true,
            discoveryUrl = "http://localhost:8080/.well-known/nuvio",
            discoveryVersion = 2,
            apiVersion = "v1",
        )
        assertTrue(ServerConfigurationStorage.saveCustom(server, DesktopStorage.Store(file)))
        assertEquals(server, ServerConfigurationStorage.loadCustom(DesktopStorage.Store(file)))

        val store = DesktopStorage.Store(file)
        store.remove("api_version")
        assertNull(ServerConfigurationStorage.loadCustom(store))
        store.putString("api_version", "v2")
        assertNull(ServerConfigurationStorage.loadCustom(store))
        assertTrue(ServerConfigurationStorage.useOfficial(store))
        assertNull(ServerConfigurationStorage.loadCustom(DesktopStorage.Store(file)))
        assertNull(store.getString("discovery_version"))
        assertNull(store.getString("api_version"))
        assertNull(store.getString("voice_chat"))
        assertNull(store.getString("signup_enabled"))
    }

    @Test
    fun loadsLegacyPreferencesWithoutProtocolFields() = withStore { file ->
        val store = DesktopStorage.Store(file)
        store.putBoolean("custom_enabled", true)
        store.putString("backend_url", "https://server.example")
        store.putBoolean("email_password_auth", true)
        assertNull(ServerConfigurationStorage.loadCustom(store))
        store.putString("publishable_key", "test")
        assertEquals(
            ServerConfiguration("https://server.example", "test", ServerCapabilities(true, false), isCustom = true),
            ServerConfigurationStorage.loadCustom(DesktopStorage.Store(file)),
        )
    }

    private fun withStore(test: (Path) -> Unit) {
        val directory = Files.createTempDirectory("server-configuration-test")
        val file = directory.resolve("server_configuration.properties")
        try {
            test(file)
        } finally {
            Files.deleteIfExists(file)
            Files.deleteIfExists(directory)
        }
    }
}
