package com.nuvio.app.features.collection

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class SupabaseCollectionBlob(
    @SerialName("profile_id") val profileId: Int = 1,
    @SerialName("collections_json") val collectionsJson: kotlinx.serialization.json.JsonElement = kotlinx.serialization.json.JsonArray(emptyList()),
    @SerialName("updated_at") val updatedAt: String? = null,
)


@Serializable
internal data class StoredCollectionCatalogSource(
    val addonId: String,
    val type: String,
    val catalogId: String,
    val genre: String? = null,
)

internal fun StoredCollectionCatalogSource.restore() = CollectionCatalogSource(
    addonId = this.addonId,
    type = this.type,
    catalogId = this.catalogId,
    genre = this.genre,
)

internal fun CollectionCatalogSource.stored() = StoredCollectionCatalogSource(
    addonId = this.addonId,
    type = this.type,
    catalogId = this.catalogId,
    genre = this.genre,
)

@Serializable
internal data class StoredTmdbCollectionFilters(
    val withGenres: String? = null,
    val withoutGenres: String? = null,
    val releaseDateGte: String? = null,
    val releaseDateLte: String? = null,
    val voteAverageGte: Double? = null,
    val voteAverageLte: Double? = null,
    val voteCountGte: Int? = null,
    val withOriginalLanguage: String? = null,
    val withOriginCountry: String? = null,
    val withKeywords: String? = null,
    val withoutKeywords: String? = null,
    val withCompanies: String? = null,
    val withoutCompanies: String? = null,
    val withNetworks: String? = null,
    val year: Int? = null,
    val watchRegion: String? = null,
    val withWatchProviders: String? = null,
    val withoutWatchProviders: String? = null,
)

internal fun StoredTmdbCollectionFilters.restore() = TmdbCollectionFilters(
    withGenres = this.withGenres,
    withoutGenres = this.withoutGenres,
    releaseDateGte = this.releaseDateGte,
    releaseDateLte = this.releaseDateLte,
    voteAverageGte = this.voteAverageGte,
    voteAverageLte = this.voteAverageLte,
    voteCountGte = this.voteCountGte,
    withOriginalLanguage = this.withOriginalLanguage,
    withOriginCountry = this.withOriginCountry,
    withKeywords = this.withKeywords,
    withoutKeywords = this.withoutKeywords,
    withCompanies = this.withCompanies,
    withoutCompanies = this.withoutCompanies,
    withNetworks = this.withNetworks,
    year = this.year,
    watchRegion = this.watchRegion,
    withWatchProviders = this.withWatchProviders,
    withoutWatchProviders = this.withoutWatchProviders,
)

internal fun TmdbCollectionFilters.stored() = StoredTmdbCollectionFilters(
    withGenres = this.withGenres,
    withoutGenres = this.withoutGenres,
    releaseDateGte = this.releaseDateGte,
    releaseDateLte = this.releaseDateLte,
    voteAverageGte = this.voteAverageGte,
    voteAverageLte = this.voteAverageLte,
    voteCountGte = this.voteCountGte,
    withOriginalLanguage = this.withOriginalLanguage,
    withOriginCountry = this.withOriginCountry,
    withKeywords = this.withKeywords,
    withoutKeywords = this.withoutKeywords,
    withCompanies = this.withCompanies,
    withoutCompanies = this.withoutCompanies,
    withNetworks = this.withNetworks,
    year = this.year,
    watchRegion = this.watchRegion,
    withWatchProviders = this.withWatchProviders,
    withoutWatchProviders = this.withoutWatchProviders,
)

@Serializable
internal data class StoredCollectionSource(
    val provider: String = "addon",
    val addonId: String? = null,
    val type: String? = null,
    val catalogId: String? = null,
    val genre: String? = null,
    val tmdbSourceType: String? = null,
    val title: String? = null,
    val tmdbId: Int? = null,
    val traktListId: Long? = null,
    val mediaType: String? = null,
    val sortBy: String? = null,
    val sortHow: String? = null,
    val filters: StoredTmdbCollectionFilters? = null,
)

internal fun StoredCollectionSource.restore() = CollectionSource(
    provider = this.provider,
    addonId = this.addonId,
    type = this.type,
    catalogId = this.catalogId,
    genre = this.genre,
    tmdbSourceType = this.tmdbSourceType,
    title = this.title,
    tmdbId = this.tmdbId,
    traktListId = this.traktListId,
    mediaType = this.mediaType,
    sortBy = this.sortBy,
    sortHow = this.sortHow,
    filters = this.filters?.restore(),
)

internal fun CollectionSource.stored() = StoredCollectionSource(
    provider = this.provider,
    addonId = this.addonId,
    type = this.type,
    catalogId = this.catalogId,
    genre = this.genre,
    tmdbSourceType = this.tmdbSourceType,
    title = this.title,
    tmdbId = this.tmdbId,
    traktListId = this.traktListId,
    mediaType = this.mediaType,
    sortBy = this.sortBy,
    sortHow = this.sortHow,
    filters = this.filters?.stored(),
)

@Serializable
internal data class StoredCollectionFolder(
    val id: String,
    val title: String,
    val coverImageUrl: String? = null,
    val focusGifUrl: String? = null,
    val focusGifEnabled: Boolean = true,
    val coverEmoji: String? = null,
    val tileShape: String = "poster",
    val hideTitle: Boolean = false,
    val sources: List<StoredCollectionSource> = emptyList(),
    val catalogSources: List<StoredCollectionCatalogSource> = emptyList(),
    val heroBackdropUrl: String? = null,
    val heroVideoUrl: String? = null,
    val titleLogoUrl: String? = null,
)

internal fun StoredCollectionFolder.restore() = CollectionFolder(
    id = this.id,
    title = this.title,
    coverImageUrl = this.coverImageUrl,
    focusGifUrl = this.focusGifUrl,
    focusGifEnabled = this.focusGifEnabled,
    coverEmoji = this.coverEmoji,
    tileShape = this.tileShape,
    hideTitle = this.hideTitle,
    sources = this.sources.map { it.restore() },
    catalogSources = this.catalogSources.map { it.restore() },
    heroBackdropUrl = this.heroBackdropUrl,
    heroVideoUrl = this.heroVideoUrl,
    titleLogoUrl = this.titleLogoUrl,
)

internal fun CollectionFolder.stored() = StoredCollectionFolder(
    id = this.id,
    title = this.title,
    coverImageUrl = this.coverImageUrl,
    focusGifUrl = this.focusGifUrl,
    focusGifEnabled = this.focusGifEnabled,
    coverEmoji = this.coverEmoji,
    tileShape = this.tileShape,
    hideTitle = this.hideTitle,
    sources = this.sources.map { it.stored() },
    catalogSources = this.catalogSources.map { it.stored() },
    heroBackdropUrl = this.heroBackdropUrl,
    heroVideoUrl = this.heroVideoUrl,
    titleLogoUrl = this.titleLogoUrl,
)

@Serializable
internal data class StoredCollection(
    val id: String,
    val title: String,
    val backdropImageUrl: String? = null,
    val pinToTop: Boolean = false,
    val viewMode: String = "TABBED_GRID",
    val showAllTab: Boolean = true,
    val folders: List<StoredCollectionFolder> = emptyList(),
)

internal fun StoredCollection.restore() = Collection(
    id = this.id,
    title = this.title,
    backdropImageUrl = this.backdropImageUrl,
    pinToTop = this.pinToTop,
    viewMode = this.viewMode,
    showAllTab = this.showAllTab,
    folders = this.folders.map { it.restore() },
)

internal fun Collection.stored() = StoredCollection(
    id = this.id,
    title = this.title,
    backdropImageUrl = this.backdropImageUrl,
    pinToTop = this.pinToTop,
    viewMode = this.viewMode,
    showAllTab = this.showAllTab,
    folders = this.folders.map { it.stored() },
)
