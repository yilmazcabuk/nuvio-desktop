package com.nuvio.app.features.servers

fun profileScopedDeviceId(clientId: String, profileId: Int): String =
    if (profileId == 1) clientId else "$clientId-p$profileId"

fun ServerConnection.withLibrarySelected(libraryId: String, selected: Boolean): ServerConnection =
    copy(libraries = libraries.map { if (it.id == libraryId) it.copy(selected = selected) else it })

private const val MAX_ACCOUNT_TOKEN_LENGTH = 1024

fun serverSyncSnapshot(
    profileId: Int,
    version: Long,
    connections: List<ServerConnection>,
    pendingPush: Boolean,
    syncedKeys: List<String>?,
    accountToken: (ServerConnection) -> String?,
): ServerSyncSnapshot = ServerSyncSnapshot(
    profileId = profileId,
    version = version,
    servers = connections.mapNotNull { connection ->
        accountToken(connection)?.takeIf { it.length <= MAX_ACCOUNT_TOKEN_LENGTH }?.let(connection::toSynced)
    },
    pendingPush = pendingPush,
    syncedKeys = syncedKeys?.toSet(),
)
