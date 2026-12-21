package com.nuvio.app.features.servers

import com.nuvio.app.features.servers.emby.EmbyProvider
import com.nuvio.app.features.servers.jellyfin.JellyfinProvider
import com.nuvio.app.features.servers.plex.PlexProvider
import com.nuvio.app.features.servers.silo.SiloProvider

internal object ServerProviders {
    internal val registered: MutableList<ServerProvider> = mutableListOf(JellyfinProvider(), EmbyProvider(), PlexProvider(), SiloProvider())

    fun forId(id: String?): ServerProvider? = registered.firstOrNull { it.id == id }
}
