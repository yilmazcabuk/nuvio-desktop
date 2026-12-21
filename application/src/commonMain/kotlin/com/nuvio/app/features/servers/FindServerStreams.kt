package com.nuvio.app.features.servers

import com.nuvio.app.features.streams.AddonStreamGroup
import com.nuvio.app.features.streams.StreamBehaviorHints
import com.nuvio.app.features.streams.StreamItem
import com.nuvio.app.features.streams.StreamProxyHeaders
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

class ServerStreamSource(
    val addonId: String,
    val addonName: String,
    val preferred: Boolean,
    private val failureMessage: suspend (ServerFailure) -> String,
    private val loader: suspend () -> List<StreamItem>,
) {
    fun loadingGroup(): AddonStreamGroup =
        AddonStreamGroup(addonName = addonName, addonId = addonId, streams = emptyList(), isLoading = true)

    suspend fun load(): AddonStreamGroup = try {
        AddonStreamGroup(addonName = addonName, addonId = addonId, streams = loader(), isLoading = false)
    } catch (error: Throwable) {
        if (error is CancellationException) currentCoroutineContext().ensureActive()
        AddonStreamGroup(
            addonName = addonName,
            addonId = addonId,
            streams = emptyList(),
            isLoading = false,
            error = failureMessage(error.serverFailure()),
        )
    }
}

class FindServerStreams(
    private val servers: ServerDirectory,
    private val matcher: () -> MatchServerTitles,
    private val failureMessage: suspend (ServerFailure) -> String,
) {
    fun isNativeRequest(videoId: String): Boolean = ServerItemRef.isServerId(videoId)

    fun canServe(type: String, videoId: String): Boolean {
        ServerItemRef.parse(videoId)?.let { ref -> return servers.connection(ref.connectionId)?.enabled == true }
        val connections = servers.enabledConnections().ifEmpty { return false }
        val request = matcher().request(type, videoId, season = null, episode = null) ?: return false
        return connections.any { matcher().supports(it, request.kind) }
    }

    fun isServerSourceId(addonId: String?): Boolean = addonId?.startsWith(GROUP_PREFIX) == true

    fun sources(
        type: String,
        videoId: String,
        season: Int?,
        episode: Int?,
        forceRefresh: Boolean = false,
    ): List<ServerStreamSource> {
        ServerItemRef.parse(videoId)?.let { ref ->
            val connection = servers.connection(ref.connectionId) ?: return emptyList()
            return listOf(source(connection, preferred = true) { candidates(ref) })
        }
        val connections = servers.enabledConnections().ifEmpty { return emptyList() }
        val request = matcher().request(type, videoId, season, episode) ?: return emptyList()
        return connections
            .filter { matcher().supports(it, request.kind) }
            .map { connection ->
                source(connection, preferred = connection.useCatalogMetadata) {
                    matcher().match(connection, request, forceRefresh).flatMap { candidates(it) }
                }
            }
    }

    private fun source(
        connection: ServerConnection,
        preferred: Boolean,
        loader: suspend () -> List<StreamItem>,
    ): ServerStreamSource =
        ServerStreamSource(
            addonId = groupId(connection.id),
            addonName = servers.sourceLabel(connection),
            preferred = preferred,
            failureMessage = failureMessage,
            loader = loader,
        )

    suspend fun candidates(ref: ServerItemRef): List<StreamItem> {
        val connection = servers.connection(ref.connectionId) ?: throw ServerException(ServerFailure.NOT_FOUND)
        val label = servers.sourceLabel(connection)
        return servers.call(ref.connectionId) { provider, session -> provider.candidates(session, ref.itemId) }
            .map { candidate ->
                StreamItem(
                    name = candidate.title,
                    description = candidate.description,
                    sourceName = label,
                    addonName = label,
                    addonId = groupId(connection.id),
                    behaviorHints = StreamBehaviorHints(
                        filename = candidate.filename,
                        videoSize = candidate.sizeBytes,
                    ),
                    serverTarget = candidate.target,
                )
            }
    }

    suspend fun prepareDownload(stream: StreamItem): StreamItem {
        val target = stream.serverTarget ?: return stream
        val download = servers.call(target.item.connectionId) { provider, session -> provider.download(session, target) }
        return stream.copy(
            url = download.url,
            externalSubtitles = download.subtitles + stream.externalSubtitles,
            behaviorHints = stream.behaviorHints.copy(
                proxyHeaders = download.headers.takeIf { it.isNotEmpty() }?.let { StreamProxyHeaders(request = it) },
            ),
        )
    }

    private fun groupId(connectionId: String) = "$GROUP_PREFIX$connectionId"

    private companion object {
        const val GROUP_PREFIX = "server:"
    }
}
