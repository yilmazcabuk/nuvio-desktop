package com.nuvio.app.features.watchprogress

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

@Serializable
@SerialName("com.nuvio.app.features.watchprogress.WatchProgressEntry")
private data class StoredWatchProgressEntry(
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
    val lastPositionMs: Long,
    val durationMs: Long,
    val lastUpdatedEpochMs: Long,
    val providerName: String? = null,
    val providerAddonId: String? = null,
    val lastStreamTitle: String? = null,
    val lastStreamSubtitle: String? = null,
    val pauseDescription: String? = null,
    val lastSourceUrl: String? = null,
    val isCompleted: Boolean = false,
    val progressPercent: Float? = null,
    val source: String = WatchProgressSourceLocal,
    val trackingProviderId: String? = null,
    val trackingProviderItemId: String? = null,
    val trackingSourceUrl: String? = null,
    val progressKey: String? = null,
    val excludedNextUpSeasons: Set<Int> = emptySet(),
)

internal object WatchProgressEntrySerializer : KSerializer<WatchProgressEntry> {
    private val wire = StoredWatchProgressEntry.serializer()
    override val descriptor = wire.descriptor

    override fun serialize(encoder: Encoder, value: WatchProgressEntry) {
        wire.serialize(encoder, StoredWatchProgressEntry(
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
            lastPositionMs = value.lastPositionMs,
            durationMs = value.durationMs,
            lastUpdatedEpochMs = value.lastUpdatedEpochMs,
            providerName = value.providerName,
            providerAddonId = value.providerAddonId,
            lastStreamTitle = value.lastStreamTitle,
            lastStreamSubtitle = value.lastStreamSubtitle,
            pauseDescription = value.pauseDescription,
            lastSourceUrl = value.lastSourceUrl,
            isCompleted = value.isCompleted,
            progressPercent = value.progressPercent,
            source = value.source,
            trackingProviderId = value.trackingProviderId,
            trackingProviderItemId = value.trackingProviderItemId,
            trackingSourceUrl = value.trackingSourceUrl,
            progressKey = value.progressKey,
            excludedNextUpSeasons = value.excludedNextUpSeasons,
        ))
    }

    override fun deserialize(decoder: Decoder): WatchProgressEntry = with(wire.deserialize(decoder)) {
        WatchProgressEntry(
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
            lastPositionMs = lastPositionMs,
            durationMs = durationMs,
            lastUpdatedEpochMs = lastUpdatedEpochMs,
            providerName = providerName,
            providerAddonId = providerAddonId,
            lastStreamTitle = lastStreamTitle,
            lastStreamSubtitle = lastStreamSubtitle,
            pauseDescription = pauseDescription,
            lastSourceUrl = lastSourceUrl,
            isCompleted = isCompleted,
            progressPercent = progressPercent,
            source = source,
            trackingProviderId = trackingProviderId,
            trackingProviderItemId = trackingProviderItemId,
            trackingSourceUrl = trackingSourceUrl,
            progressKey = progressKey,
            excludedNextUpSeasons = excludedNextUpSeasons,
        )
    }
}
