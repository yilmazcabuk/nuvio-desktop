package com.nuvio.app.features.servers

import kotlinx.serialization.Serializable

@Serializable
internal data class StoredLibrary(
    val id: String,
    val name: String,
    val kind: ServerMediaKind,
    val selected: Boolean = true,
)

@Serializable
internal data class StoredConnection(
    val id: String,
    val providerId: String,
    val name: String,
    val address: String,
    val remoteServerId: String,
    val remoteUserId: String,
    val userName: String,
    val credentialRef: String,
    val libraries: List<StoredLibrary> = emptyList(),
    val enabled: Boolean = true,
    val useCatalogMetadata: Boolean = false,
    val importWatchState: Boolean = false,
) {
    fun restore() = ServerConnection(
        id, providerId, name, address, remoteServerId, remoteUserId, userName, credentialRef,
        libraries.map { ServerLibrary(it.id, it.name, it.kind, it.selected) },
        enabled, useCatalogMetadata, importWatchState,
    )

    companion object {
        fun from(connection: ServerConnection) = with(connection) {
            StoredConnection(
                id, providerId, name, address, remoteServerId, remoteUserId, userName, credentialRef,
                libraries.map { StoredLibrary(it.id, it.name, it.kind, it.selected) },
                enabled, useCatalogMetadata, importWatchState,
            )
        }
    }
}
