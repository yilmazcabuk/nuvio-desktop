package com.nuvio.app.features.servers

class ServerReconciliation(
    val connections: List<ServerConnection>,
    val credentialsChanged: Boolean,
)

fun reconcileServerConnections(
    current: List<ServerConnection>,
    servers: List<SyncedServer>,
    snapshot: ServerSyncSnapshot,
    newId: (String) -> String,
    token: (String) -> String?,
    provider: (ServerConnection) -> ServerProvider?,
    writeCredential: (String, String) -> Unit,
    deleteCredential: (String) -> Unit,
    clearFailure: (String) -> Unit,
): ServerReconciliation {
    val currentByKey = current.associateBy { serverKey(it.providerId, it.remoteServerId, it.remoteUserId) }
    val usedIds = mutableSetOf<String>()
    var changed = false
    val merged = servers.map { server ->
        val local = currentByKey[server.key]
        val credentialRef = local?.credentialRef ?: newId("k")
        val id = local?.id ?: server.id.takeUnless { id -> current.any { it.id == id } || id in usedIds } ?: newId("c")
        usedIds += id
        val localToken = local?.let { token(credentialRef) }
        val chosen = localToken?.takeIf { provider(local)?.keepsLocalToken(it, server.token) == true } ?: server.token
        if (token(credentialRef) != chosen) {
            writeCredential(credentialRef, chosen)
            local?.let { clearFailure(it.id) }
            changed = true
        }
        server.toConnection(id, credentialRef)
    }
    val offered = snapshot.servers.mapTo(mutableSetOf()) { it.key }
    val deviceOnly = current.filter {
        it.id !in usedIds && serverKey(it.providerId, it.remoteServerId, it.remoteUserId) !in offered
    }
    usedIds += deviceOnly.map { it.id }
    val connections = merged + deviceOnly
    current.filter { it.id !in usedIds }.forEach { removed ->
        deleteCredential(removed.credentialRef)
        clearFailure(removed.id)
    }
    return ServerReconciliation(connections, changed)
}
