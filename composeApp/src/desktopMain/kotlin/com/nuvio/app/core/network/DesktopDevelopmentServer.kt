package com.nuvio.app.core.network

import co.touchlab.kermit.Logger
import java.net.URI
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/** Opt-in Gradle runs use separate data so they cannot reuse an installed app's account. */
internal object DesktopDevelopmentServer {
    private val url = System.getProperty("nuvio.desktop.serverUrl")
        ?.trim()?.trimEnd('/')?.takeIf(String::isNotEmpty)

    val directoryName = url?.let { "Nuvio-dev-${UUID.nameUUIDFromBytes(it.encodeToByteArray())}" } ?: "Nuvio"

    fun connect() {
        val endpoint = url ?: return
        val uri = URI(endpoint)
        require(uri.scheme in setOf("http", "https") && uri.host in setOf("localhost", "127.0.0.1", "[::1]") &&
            uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null
        ) { "NUVIO_DESKTOP_SERVER_URL must be a loopback HTTP(S) server URL" }
        val current = ServerConfigurationRepository.active.value
        if (current.isCustom && current.backendUrl != endpoint) {
            Logger.w { "Using the server selected in the development profile instead of NUVIO_DESKTOP_SERVER_URL" }
            return
        }
        val discovered = runBlocking {
            withTimeoutOrNull(4_000) { ServerDiscoveryService.discover(endpoint).getOrNull() }
        }
        if (discovered == null && current.isNuvioApi) return // Previously connected, now offline.
        check(discovered != null && discovered.isNuvioApi && discovered.backendUrl == endpoint) {
            "Start nuvio-api and check that its discovery v2 backend_url matches $endpoint"
        }
        if (current != discovered) check(ServerConfigurationRepository.saveCustom(discovered))
        Logger.i { "Connected to local Nuvio API ${discovered.apiVersion} at $endpoint using discovery v2" }
    }
}
