package com.nuvio.app.features.library

import com.nuvio.app.features.home.PosterShape
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

@Serializable
@SerialName("com.nuvio.app.features.library.LibraryItem")
private data class StoredLibraryItem(
    val id: String,
    val type: String,
    val name: String,
    val poster: String? = null,
    val banner: String? = null,
    val logo: String? = null,
    val description: String? = null,
    val releaseInfo: String? = null,
    val imdbRating: String? = null,
    val genres: List<String> = emptyList(),
    val posterShape: PosterShape = PosterShape.Poster,
    val addonBaseUrl: String? = null,
    val listKeys: Set<String> = emptySet(),
    val traktRank: Int? = null,
    val listRanks: Map<String, Int> = emptyMap(),
    val imdbId: String? = null,
    val tmdbId: Int? = null,
    val traktId: Int? = null,
    val mediaCategory: String? = null,
    val rawPosterUrl: String? = null,
    val landscapePoster: String? = null,
    val trackingProviderId: String? = null,
    val trackingProviderItemId: String? = null,
    val trackingSourceUrl: String? = null,
    val savedAtEpochMs: Long,
)

internal object LibraryItemSerializer : KSerializer<LibraryItem> {
    private val wire = StoredLibraryItem.serializer()
    override val descriptor = wire.descriptor

    override fun serialize(encoder: Encoder, value: LibraryItem) {
        wire.serialize(encoder, StoredLibraryItem(
            id = value.id,
            type = value.type,
            name = value.name,
            poster = value.poster,
            banner = value.banner,
            logo = value.logo,
            description = value.description,
            releaseInfo = value.releaseInfo,
            imdbRating = value.imdbRating,
            genres = value.genres,
            posterShape = value.posterShape,
            addonBaseUrl = value.addonBaseUrl,
            listKeys = value.listKeys,
            traktRank = value.traktRank,
            listRanks = value.listRanks,
            imdbId = value.imdbId,
            tmdbId = value.tmdbId,
            traktId = value.traktId,
            mediaCategory = value.mediaCategory,
            rawPosterUrl = value.rawPosterUrl,
            landscapePoster = value.landscapePoster,
            trackingProviderId = value.trackingProviderId,
            trackingProviderItemId = value.trackingProviderItemId,
            trackingSourceUrl = value.trackingSourceUrl,
            savedAtEpochMs = value.savedAtEpochMs,
        ))
    }

    override fun deserialize(decoder: Decoder): LibraryItem = with(wire.deserialize(decoder)) {
        LibraryItem(
            id = id,
            type = type,
            name = name,
            poster = poster,
            banner = banner,
            logo = logo,
            description = description,
            releaseInfo = releaseInfo,
            imdbRating = imdbRating,
            genres = genres,
            posterShape = posterShape,
            addonBaseUrl = addonBaseUrl,
            listKeys = listKeys,
            traktRank = traktRank,
            listRanks = listRanks,
            imdbId = imdbId,
            tmdbId = tmdbId,
            traktId = traktId,
            mediaCategory = mediaCategory,
            rawPosterUrl = rawPosterUrl,
            landscapePoster = landscapePoster,
            trackingProviderId = trackingProviderId,
            trackingProviderItemId = trackingProviderItemId,
            trackingSourceUrl = trackingSourceUrl,
            savedAtEpochMs = savedAtEpochMs,
        )
    }
}
