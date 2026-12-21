package com.nuvio.app.features.collection

import com.nuvio.app.features.home.PosterShape

data class CollectionCatalogSource(
    val addonId: String,
    val type: String,
    val catalogId: String,
    val genre: String? = null,
)

data class CollectionSource(
    val provider: String = "addon",
    override val addonId: String? = null,
    override val type: String? = null,
    override val catalogId: String? = null,
    val genre: String? = null,
    override val tmdbSourceType: String? = null,
    val title: String? = null,
    val tmdbId: Int? = null,
    override val traktListId: Long? = null,
    val mediaType: String? = null,
    val sortBy: String? = null,
    val sortHow: String? = null,
    val filters: TmdbCollectionFilters? = null,
) : SourceDefinition {
    override val isTmdb: Boolean
        get() = provider.equals("tmdb", ignoreCase = true)

    override val isTrakt: Boolean
        get() = provider.equals("trakt", ignoreCase = true)

    fun addonCatalogSource(): CollectionCatalogSource? {
        if (isTmdb || isTrakt) return null
        val sourceAddonId = addonId?.takeIf { it.isNotBlank() } ?: return null
        val sourceType = type?.takeIf { it.isNotBlank() } ?: return null
        val sourceCatalogId = catalogId?.takeIf { it.isNotBlank() } ?: return null
        return CollectionCatalogSource(
            addonId = sourceAddonId,
            type = sourceType,
            catalogId = sourceCatalogId,
            genre = genre.normalizedOptionalGenre(),
        )
    }
}

fun CollectionSource.catalogRouteKey(): String =
    when {
        isTmdb -> {
            "tmdb_${tmdbSourceType}_${tmdbId}_${mediaType}_${sortBy}_${filters.hashCode()}"
        }

        isTrakt -> {
            "trakt_${traktListId}_${mediaType}_${TraktListSort.normalize(sortBy)}_${TraktSortHow.normalize(sortHow)}"
        }

        else -> {
            "addon_${addonId}_${type}_${catalogId}_${genre.orEmpty()}"
        }
    }

enum class TmdbCollectionSourceType {
    LIST,
    COLLECTION,
    COMPANY,
    NETWORK,
    DISCOVER,
    PERSON,
    DIRECTOR,
}

enum class TmdbCollectionMediaType(val value: String) {
    MOVIE("movie"),
    TV("tv");

    companion object {
        fun fromString(value: String?): TmdbCollectionMediaType =
            when (value?.trim()?.lowercase()) {
                "tv", "series" -> TV
                else -> MOVIE
            }
    }
}

data class TmdbCollectionFilters(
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

data class TmdbSourceImportMetadata(
    val title: String? = null,
    val coverImageUrl: String? = null,
)

data class TmdbPresetSource(
    val label: String,
    val source: CollectionSource,
)

data class CollectionFolder(
    override val id: String,
    override val title: String,
    val coverImageUrl: String? = null,
    val focusGifUrl: String? = null,
    val focusGifEnabled: Boolean = true,
    val mobileFocusGifEnabled: Boolean = true,
    val coverEmoji: String? = null,
    val tileShape: String = "poster",
    val hideTitle: Boolean = false,
    val sources: List<CollectionSource> = emptyList(),
    val catalogSources: List<CollectionCatalogSource> = emptyList(),
    val heroBackdropUrl: String? = null,
    val heroVideoUrl: String? = null,
    val titleLogoUrl: String? = null,
) : FolderDefinition {
    val posterShape: PosterShape
        get() = when (tileShape.lowercase()) {
            "poster" -> PosterShape.Poster
            "landscape", "wide" -> PosterShape.Landscape
            "square" -> PosterShape.Square
            else -> PosterShape.Poster
        }

    override val resolvedSources: List<CollectionSource>
        get() = sources.ifEmpty {
            catalogSources.map { source ->
                CollectionSource(
                    provider = "addon",
                    addonId = source.addonId,
                    type = source.type,
                    catalogId = source.catalogId,
                    genre = source.genre.normalizedOptionalGenre(),
                )
            }
        }

    val resolvedCatalogSources: List<CollectionCatalogSource>
        get() = resolvedSources.mapNotNull { it.addonCatalogSource() }
}

data class Collection(
    override val id: String,
    override val title: String,
    val backdropImageUrl: String? = null,
    val pinToTop: Boolean = false,
    val viewMode: String = "TABBED_GRID",
    val showAllTab: Boolean = true,
    override val folders: List<CollectionFolder> = emptyList(),
) : CollectionDefinition {
    val folderViewMode: FolderViewMode
        get() = FolderViewMode.fromString(viewMode)
}

private fun String?.normalizedOptionalGenre(): String? =
    this
        ?.trim()
        ?.takeIf { it.isNotEmpty() && !it.equals("none", ignoreCase = true) }

data class AvailableCatalog(
    val addonId: String,
    val addonName: String,
    val type: String,
    val catalogId: String,
    val catalogName: String,
    val genreOptions: List<String> = emptyList(),
    val genreRequired: Boolean = false,
)


data class ValidationResult(
    val valid: Boolean,
    val error: String? = null,
    val collectionCount: Int = 0,
    val folderCount: Int = 0,
)


data class TmdbCompanySearchResult(
    val id: Int,
    val name: String? = null,
    val originCountry: String? = null,
)

data class TmdbCollectionSearchResult(
    val id: Int,
    val name: String? = null,
    val posterPath: String? = null,
    val backdropPath: String? = null,
)

fun parseTmdbId(input: String): Int? {
    val trimmed = input.trim()
    trimmed.toIntOrNull()?.let { return it }
    return Regex("""(?:list|collection|company|network|person)/(\d+)""")
        .find(trimmed)
        ?.groupValues
        ?.getOrNull(1)
        ?.toIntOrNull()
        ?: Regex("""[?&]id=(\d+)""")
            .find(trimmed)
            ?.groupValues
            ?.getOrNull(1)
            ?.toIntOrNull()
}
