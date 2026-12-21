package com.nuvio.app.features.watched

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

@Serializable
@SerialName("com.nuvio.app.features.watched.WatchedItem")
private data class StoredWatchedItem(
    val id: String,
    val type: String,
    val name: String,
    val poster: String? = null,
    val releaseInfo: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val videoId: String? = null,
    val trackingProviderId: String? = null,
    val trackingProviderItemId: String? = null,
    val trackingSourceUrl: String? = null,
    val markedAtEpochMs: Long,
)

internal object WatchedItemSerializer : KSerializer<WatchedItem> {
    private val wire = StoredWatchedItem.serializer()
    override val descriptor = wire.descriptor

    override fun serialize(encoder: Encoder, value: WatchedItem) {
        wire.serialize(encoder, StoredWatchedItem(
            id = value.id,
            type = value.type,
            name = value.name,
            poster = value.poster,
            releaseInfo = value.releaseInfo,
            season = value.season,
            episode = value.episode,
            videoId = value.videoId,
            trackingProviderId = value.trackingProviderId,
            trackingProviderItemId = value.trackingProviderItemId,
            trackingSourceUrl = value.trackingSourceUrl,
            markedAtEpochMs = value.markedAtEpochMs,
        ))
    }

    override fun deserialize(decoder: Decoder): WatchedItem = with(wire.deserialize(decoder)) {
        WatchedItem(
            id = id,
            type = type,
            name = name,
            poster = poster,
            releaseInfo = releaseInfo,
            season = season,
            episode = episode,
            videoId = videoId,
            trackingProviderId = trackingProviderId,
            trackingProviderItemId = trackingProviderItemId,
            trackingSourceUrl = trackingSourceUrl,
            markedAtEpochMs = markedAtEpochMs,
        )
    }
}
