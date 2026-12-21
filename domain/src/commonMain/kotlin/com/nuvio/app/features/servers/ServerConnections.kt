package com.nuvio.app.features.servers

import com.nuvio.app.features.details.MetaDetails
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.streams.StreamSubtitle
import com.nuvio.app.features.tracking.TrackingExternalIds

data class ServerLibrary(
    val id: String,
    val name: String,
    val kind: ServerMediaKind,
    val selected: Boolean = true,
) {
    fun holds(kind: ServerMediaKind): Boolean =
        this.kind == kind || (this.kind == ServerMediaKind.MIXED && kind != ServerMediaKind.COLLECTION)
}

data class ServerConnection(
    val id: String,
    val providerId: String,
    val name: String,
    val address: String,
    val remoteServerId: String,
    val remoteUserId: String,
    val userName: String,
    val credentialRef: String,
    val libraries: List<ServerLibrary> = emptyList(),
    val enabled: Boolean = true,
    val useCatalogMetadata: Boolean = false,
    val importWatchState: Boolean = false,
) {
    val selectedLibraries: List<ServerLibrary>
        get() = libraries.filter { it.selected }

    fun selectedLibraries(kind: ServerMediaKind): List<ServerLibrary> =
        selectedLibraries.filter { it.holds(kind) }
}

class ServerSession(
    val connection: ServerConnection,
    val token: String,
) {
    override fun toString(): String = "ServerSession(connection=${connection.id})"
}

class ServerSignIn(
    val address: String,
    val serverName: String,
    val serverId: String,
    val userId: String,
    val userName: String,
    val token: String,
) {
    override fun toString(): String = "ServerSignIn(serverId=$serverId)"
}

data class ServerTitle(
    val preview: MetaPreview,
    val externalIds: TrackingExternalIds = TrackingExternalIds(),
)

data class ServerItemDetails(
    val meta: MetaDetails,
    val externalIds: TrackingExternalIds,
    val userStates: List<ServerUserState> = emptyList(),
)

enum class ServerPlayMethod(val wireName: String) {
    DIRECT_PLAY("DirectPlay"),
    DIRECT_STREAM("DirectStream"),
    TRANSCODE("Transcode"),
}

class ServerDownload(
    val url: String,
    val headers: Map<String, String>,
    val subtitles: List<StreamSubtitle> = emptyList(),
) {
    override fun toString(): String = "ServerDownload(headers=${headers.size}, subtitles=${subtitles.size})"
}

class ServerPlaybackSession(
    val target: ServerPlaybackTarget,
    val mediaSourceId: String,
    val url: String,
    val headers: Map<String, String>,
    val subtitles: List<StreamSubtitle>,
    val playSessionId: String?,
    val playMethod: ServerPlayMethod,
    val audioTracks: List<ServerTrack> = emptyList(),
    val burnInSubtitles: List<ServerTrack> = emptyList(),
    val transcodeReasons: List<String> = emptyList(),
) {
    override fun toString(): String = "ServerPlaybackSession(item=${target.item.itemId}, method=$playMethod)"
}


fun Throwable.serverFailure(): ServerFailure = (this as? ServerException)?.failure ?: ServerFailure.FAILED

fun mergeLibraries(previous: List<ServerLibrary>, current: List<ServerLibrary>): List<ServerLibrary> {
    val selection = previous.associate { it.id to it.selected }
    return current.map { library -> library.copy(selected = selection[library.id] ?: true) }
}
