package com.nuvio.app.features.servers.plex

import com.nuvio.app.features.servers.ServerException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

class ReachPlexServer {
    private val probes = Semaphore(5)

    /**
     * Tries every address of [server] at once and keeps the best one that answers as that server: the internet address
     * first, since a phone takes it out of the house, then the home network, then Plex Relay. Unencrypted addresses are
     * only used on the home network.
     */
    suspend fun reach(server: PlexServer, machineId: suspend (String) -> String?): PlexServer {
        val candidates = server.addresses.filter { it.uri.startsWith("https://", ignoreCase = true) || it.local }
        val answered = coroutineScope {
            candidates.map { address ->
                async {
                    val answer = try {
                        probes.withPermit { withTimeoutOrNull(8_000L) { machineId(address.uri) } }
                    } catch (_: ServerException) {
                        null
                    }
                    address.takeIf { answer == server.machineId }
                }
            }.awaitAll().filterNotNull()
        }
        return server.bestConnection(answered)
    }
}
