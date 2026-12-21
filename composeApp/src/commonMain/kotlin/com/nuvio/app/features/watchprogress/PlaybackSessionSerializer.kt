package com.nuvio.app.features.watchprogress

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

@Serializable
private data class StoredPlaybackSession(
    val profileId: Int,
    val contentType: String,
    val parentMetaId: String,
    val parentMetaType: String,
    val videoId: String,
    val title: String,
    val logo: String? = null,
    val poster: String? = null,
    val background: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val episodeTitle: String? = null,
    val episodeThumbnail: String? = null,
    val providerName: String? = null,
    val providerAddonId: String? = null,
    val lastStreamTitle: String? = null,
    val lastStreamSubtitle: String? = null,
    val pauseDescription: String? = null,
    val lastSourceUrl: String? = null,
)

object PlaybackSessionSerializer : KSerializer<WatchProgressPlaybackSession> {
    private val stored = StoredPlaybackSession.serializer()
    override val descriptor = stored.descriptor

    override fun deserialize(decoder: Decoder): WatchProgressPlaybackSession =
        with(stored.deserialize(decoder)) {
            WatchProgressPlaybackSession(
                profileId = profileId,
                contentType = contentType,
                parentMetaId = parentMetaId,
                parentMetaType = parentMetaType,
                videoId = videoId,
                title = title,
                logo = logo,
                poster = poster,
                background = background,
                seasonNumber = seasonNumber,
                episodeNumber = episodeNumber,
                episodeTitle = episodeTitle,
                episodeThumbnail = episodeThumbnail,
                providerName = providerName,
                providerAddonId = providerAddonId,
                lastStreamTitle = lastStreamTitle,
                lastStreamSubtitle = lastStreamSubtitle,
                pauseDescription = pauseDescription,
                lastSourceUrl = lastSourceUrl,
            )
        }

    override fun serialize(encoder: Encoder, value: WatchProgressPlaybackSession) {
        val record = StoredPlaybackSession(
            profileId = value.profileId,
            contentType = value.contentType,
            parentMetaId = value.parentMetaId,
            parentMetaType = value.parentMetaType,
            videoId = value.videoId,
            title = value.title,
            logo = value.logo,
            poster = value.poster,
            background = value.background,
            seasonNumber = value.seasonNumber,
            episodeNumber = value.episodeNumber,
            episodeTitle = value.episodeTitle,
            episodeThumbnail = value.episodeThumbnail,
            providerName = value.providerName,
            providerAddonId = value.providerAddonId,
            lastStreamTitle = value.lastStreamTitle,
            lastStreamSubtitle = value.lastStreamSubtitle,
            pauseDescription = value.pauseDescription,
            lastSourceUrl = value.lastSourceUrl,
        )
        stored.serialize(encoder, record)
    }
}
