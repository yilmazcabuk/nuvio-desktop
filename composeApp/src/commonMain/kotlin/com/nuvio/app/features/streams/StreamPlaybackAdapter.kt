package com.nuvio.app.features.streams

import com.nuvio.app.features.debrid.DirectDebridPlayableResult
import com.nuvio.app.features.debrid.DirectDebridPlaybackResolver
import com.nuvio.app.features.player.sanitizePlaybackHeaders
import com.nuvio.app.features.player.sanitizePlaybackResponseHeaders
import com.nuvio.app.features.servers.ServerPlayback
import com.nuvio.app.features.usenet.UsenetPlayback

internal class StreamPlaybackAdapter(
    private val launch: StreamLaunch,
    private val videoId: () -> String,
    private val resolveLaunchContentLanguage: (String?) -> String?,
) : StreamPreparationPort<StreamItem, DirectDebridPlayableResult> {
    val autoPlay = PrepareStreamForAutoPlay(this, StreamsRepository::skipAutoPlayStream, ::reload)

    fun reload() = StreamsRepository.reload(
        launch.type, videoId(), launch.parentMetaId,
        launch.seasonNumber, launch.episodeNumber, launch.manualSelection,
    )

    override suspend fun prepareUsenet(stream: StreamItem) =
        UsenetPlayback.prepare(stream, launch.seasonNumber, launch.episodeNumber)

    override suspend fun prepareServer(stream: StreamItem) = ServerPlayback.prepare(stream)

    override suspend fun resolveDebrid(stream: StreamItem): PreparedStream<StreamItem, DirectDebridPlayableResult> =
        when (val result = DirectDebridPlaybackResolver.resolveToPlayableStream(
            stream = stream, season = launch.seasonNumber, episode = launch.episodeNumber,
        )) {
            is DirectDebridPlayableResult.Success -> PreparedStream.Ready(result.stream)
            else -> PreparedStream.Failed(result, stale = result == DirectDebridPlayableResult.Stale)
        }

    fun key() = StreamLinkCacheRepository.contentKey(
        launch.type, videoId(), launch.parentMetaId, launch.seasonNumber, launch.episodeNumber,
    )

    fun cached(key: String, hours: Long) = StreamLinkCacheRepository.getValid(key, hours * 3_600_000L)

    fun remove(key: String) = StreamLinkCacheRepository.remove(key)

    fun rememberRelease(stream: StreamItem, fallbackLanguage: String? = null, contentKey: String = key()) {
        UsenetPlayback.rememberForReuse(contentKey, stream, resolveLaunchContentLanguage(fallbackLanguage))
    }

    fun remember(stream: StreamItem, sourceUrl: String, listed: StreamItem = stream) {
        when (streamLinkReuse(UsenetPlayback.isEngineUrl(sourceUrl), stream.serverTarget != null)) {
            StreamLinkReuse.RELEASE -> rememberRelease(listed)
            StreamLinkReuse.DIRECT -> save(stream, sourceUrl)
            StreamLinkReuse.NONE -> Unit
        }
    }

    fun rememberTorrent(stream: StreamItem) = save(stream, null)

    private fun save(stream: StreamItem, sourceUrl: String?) {
        val torrent = sourceUrl == null
        StreamLinkCacheRepository.save(
            contentKey = key(),
            url = sourceUrl.orEmpty(),
            streamName = stream.streamLabel,
            addonName = stream.addonName,
            addonId = stream.addonId,
            requestHeaders = if (torrent) emptyMap() else sanitizePlaybackHeaders(stream.behaviorHints.proxyHeaders?.request),
            responseHeaders = if (torrent) emptyMap() else sanitizePlaybackResponseHeaders(stream.behaviorHints.proxyHeaders?.response),
            filename = stream.behaviorHints.filename,
            videoHash = stream.behaviorHints.videoHash,
            videoSize = stream.behaviorHints.videoSize,
            infoHash = stream.p2pInfoHash,
            fileIdx = stream.p2pFileIdx,
            bingeGroup = stream.behaviorHints.bingeGroup,
            sources = if (torrent) stream.sources else emptyList(),
            streamType = if (torrent) null else stream.streamType,
            contentLanguage = resolveLaunchContentLanguage(null),
            addonLogo = stream.addonLogo,
            streamDescription = stream.streamSubtitle,
            clearKeys = if (torrent) null else stream.behaviorHints.clearKeys,
        )
    }
}
