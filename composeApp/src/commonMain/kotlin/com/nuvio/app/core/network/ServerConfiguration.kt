package com.nuvio.app.core.network

import com.nuvio.app.core.build.AppFeaturePolicy
import com.nuvio.app.core.server.application.ServerSelection
import com.nuvio.app.core.server.application.ServerStore

// Platform settings and build policy enter the application at this boundary.
object ServerConfigurationRepository {
    internal val selection = ServerSelection(
        store = object : ServerStore {
            override fun loadCustom() = ServerConfigurationStorage.loadCustom()
            override fun saveCustom(server: ServerConfiguration) = ServerConfigurationStorage.saveCustom(server)
            override fun useOfficial() = ServerConfigurationStorage.useOfficial()
        },
        official = officialConfiguration(),
        allowCustom = AppFeaturePolicy.customServerConnectionsEnabled,
    )

    val active = selection.active
    fun saveCustom(configuration: ServerConfiguration) = selection.saveCustom(configuration)
    fun useOfficial() = selection.useOfficial()
}

internal val ServerConfiguration.isPublicHost: Boolean
    get() = isPublicServerHost(backendUrl)

internal fun officialConfiguration() = ServerConfiguration(
    backendUrl = SupabaseConfig.URL.trim().trimEnd('/'),
    publishableKey = SupabaseConfig.ANON_KEY.trim(),
    capabilities = ServerCapabilities(
        emailPasswordAuth = true,
        tvLogin = true,
        watchParty = true,
    ),
    isCustom = false,
    fallbackBackendUrl = SupabaseConfig.FALLBACK_URL.trim().trimEnd('/').takeIf { it.isNotBlank() },
)

internal fun isPublicServerHost(url: String): Boolean {
    val host = runCatching { io.ktor.http.Url(url).host.lowercase() }.getOrNull() ?: return true
    if (host == "localhost" || host.endsWith(".local") || host == "::1") return false
    if (host.startsWith("127.") || host.startsWith("10.") || host.startsWith("192.168.")) return false
    val parts = host.split('.')
    if (parts.size == 4) {
        val first = parts[0].toIntOrNull()
        val second = parts[1].toIntOrNull()
        if (first == 172 && second != null && second in 16..31) return false
        if (first == 169 && second == 254) return false
    }
    return true
}
