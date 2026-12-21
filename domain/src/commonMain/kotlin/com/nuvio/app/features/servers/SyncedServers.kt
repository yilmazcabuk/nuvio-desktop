package com.nuvio.app.features.servers

data class SyncedServer(
    val id: String,
    val providerId: String,
    val name: String,
    val address: String,
    val remoteServerId: String,
    val remoteUserId: String,
    val userName: String,
    val token: String,
    val libraries: List<SyncedLibrary> = emptyList(),
    val enabled: Boolean = true,
    val useCatalogMetadata: Boolean = false,
    val importWatchState: Boolean? = null,
) {
    val key: String
        get() = serverKey(providerId, remoteServerId, remoteUserId)

    override fun toString(): String = "SyncedServer(id=$id, provider=$providerId)"
}

data class SyncedLibrary(
    val id: String,
    val name: String,
    val kind: String,
    val selected: Boolean,
)

class ServerSyncSnapshot(
    val profileId: Int,
    val version: Long,
    val servers: List<SyncedServer>,
    val pendingPush: Boolean,
    val syncedKeys: Set<String>?,
)

fun serverKey(providerId: String, remoteServerId: String, remoteUserId: String): String =
    "$providerId|$remoteServerId|$remoteUserId"

fun mergeSyncedServers(
    local: List<SyncedServer>,
    remote: List<SyncedServer>,
    syncedKeys: Set<String>?,
): List<SyncedServer> {
    val localByKey = local.associateBy { it.key }
    val remoteKeys = remote.mapTo(mutableSetOf()) { it.key }
    val kept = remote.map { server ->
        localByKey[server.key]?.let { local ->
            server.copy(id = local.id, importWatchState = server.importWatchState ?: local.importWatchState)
        } ?: server
    }
    val added = local.filter { it.key !in remoteKeys && (syncedKeys == null || it.key !in syncedKeys) }
    return kept + added
}

fun ServerConnection.toSynced(token: String) = SyncedServer(
    id = id,
    providerId = providerId,
    name = name,
    address = address,
    remoteServerId = remoteServerId,
    remoteUserId = remoteUserId,
    userName = userName,
    token = token,
    libraries = libraries.map { SyncedLibrary(it.id, it.name, it.kind.contentType, it.selected) },
    enabled = enabled,
    useCatalogMetadata = useCatalogMetadata,
    importWatchState = importWatchState,
)

fun SyncedServer.toConnection(id: String, credentialRef: String) = ServerConnection(
    id = id,
    providerId = providerId,
    name = name,
    address = address,
    remoteServerId = remoteServerId,
    remoteUserId = remoteUserId,
    userName = userName,
    credentialRef = credentialRef,
    libraries = libraries.mapNotNull { library ->
        ServerMediaKind.entries.firstOrNull { it.contentType == library.kind }?.let { kind ->
            ServerLibrary(library.id, library.name, kind, library.selected)
        }
    },
    enabled = enabled,
    useCatalogMetadata = useCatalogMetadata,
    importWatchState = importWatchState ?: false,
)
