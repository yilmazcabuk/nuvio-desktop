package com.nuvio.app.features.servers.plex

fun PlexServer.bestConnection(answered: List<PlexAddress>): PlexServer {
    val best = answered.minWithOrNull(compareBy({ rank(it) }, { !it.uri.startsWith("https://", ignoreCase = true) }))
        ?: return reached(PlexReach.OFFLINE, null)
    val reach = when {
        best.relay -> PlexReach.RELAY
        best.local -> PlexReach.LOCAL
        else -> PlexReach.REMOTE
    }
    return reached(reach, best.uri)
}

private fun rank(address: PlexAddress): Int = when {
    address.relay -> 2
    address.local -> 1
    else -> 0
}
