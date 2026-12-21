package com.nuvio.app.features.watched

import com.nuvio.app.features.tracking.TrackingAttributedItem

data class WatchedItem(
    override val id: String,
    override val type: String,
    val name: String,
    val poster: String? = null,
    val releaseInfo: String? = null,
    override val season: Int? = null,
    override val episode: Int? = null,
    val videoId: String? = null,
    override val trackingProviderId: String? = null,
    override val trackingProviderItemId: String? = null,
    override val trackingSourceUrl: String? = null,
    override val markedAtEpochMs: Long,
) : TrackingAttributedItem, WatchedRecord<WatchedItem> {
    override fun normalizedMarkedAt(): WatchedItem {
        val normalized = normalizeWatchedMarkedAtEpochMs(markedAtEpochMs)
        return if (normalized == markedAtEpochMs) this else copy(markedAtEpochMs = normalized)
    }

    override val trackingContentId: String
        get() = id
}

val WatchedItem.isEpisode: Boolean
    get() = season != null && episode != null
