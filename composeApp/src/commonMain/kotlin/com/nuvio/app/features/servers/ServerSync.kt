package com.nuvio.app.features.servers

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.encodeToJsonElement

@Serializable
internal data class SyncedServerWire(
    val id: String,
    @SerialName("provider_id") val providerId: String,
    val name: String,
    val address: String,
    @SerialName("remote_server_id") val remoteServerId: String,
    @SerialName("remote_user_id") val remoteUserId: String,
    @SerialName("user_name") val userName: String,
    val token: String,
    val libraries: List<SyncedLibraryWire> = emptyList(),
    val enabled: Boolean = true,
    @SerialName("use_catalog_metadata") val useCatalogMetadata: Boolean = false,
    @SerialName("import_watch_state") val importWatchState: Boolean? = null,
) {
    fun restore() = SyncedServer(
        id, providerId, name, address, remoteServerId, remoteUserId, userName, token,
        libraries.map { SyncedLibrary(it.id, it.name, it.kind, it.selected) },
        enabled, useCatalogMetadata, importWatchState,
    )

    override fun toString(): String = "SyncedServer(id=$id, provider=$providerId)"
}

@Serializable
internal data class SyncedLibraryWire(
    val id: String,
    val name: String,
    val kind: String,
    val selected: Boolean,
)

@Serializable
internal data class ServerSyncState(
    val pendingPush: Boolean = false,
    val syncedKeys: List<String>? = null,
)

private val syncJson = Json { encodeDefaults = true }

fun List<SyncedServer>.toSyncPayload(): JsonElement = syncJson.encodeToJsonElement(
    map { server ->
        with(server) {
            SyncedServerWire(
                id, providerId, name, address, remoteServerId, remoteUserId, userName, token,
                libraries.map { SyncedLibraryWire(it.id, it.name, it.kind, it.selected) },
                enabled, useCatalogMetadata, importWatchState,
            )
        }
    },
)
