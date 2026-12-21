package com.nuvio.app.features.servers

import kotlinx.coroutines.CancellationException

suspend fun connectToServer(
    provider: ServerProvider,
    signIn: ServerSignIn,
    connections: List<ServerConnection>,
    newId: (String) -> String,
    isCurrent: () -> Boolean,
    store: (ServerConnection, String) -> Unit,
    deleteCredential: (String) -> Unit,
): ServerConnection {
    val existing = connections.firstOrNull {
        it.providerId == provider.id &&
            it.remoteServerId == signIn.serverId &&
            it.remoteUserId == signIn.userId
    }
    val draft = ServerConnection(
        id = existing?.id ?: newId("c"),
        providerId = provider.id,
        name = signIn.serverName,
        address = signIn.address,
        remoteServerId = signIn.serverId,
        remoteUserId = signIn.userId,
        userName = signIn.userName,
        credentialRef = newId("k"),
        libraries = existing?.libraries.orEmpty(),
        enabled = true,
        useCatalogMetadata = existing?.useCatalogMetadata ?: false,
        importWatchState = existing?.importWatchState ?: false,
    )
    val libraries = provider.libraries(ServerSession(draft, signIn.token))
    if (!isCurrent()) {
        throw CancellationException("Server scope changed")
    }
    val connection = draft.copy(libraries = mergeLibraries(existing?.libraries.orEmpty(), libraries))
    store(connection, signIn.token)
    existing?.let { deleteCredential(it.credentialRef) }
    return connection
}
