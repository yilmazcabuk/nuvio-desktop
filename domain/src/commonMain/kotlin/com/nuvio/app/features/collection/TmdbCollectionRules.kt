package com.nuvio.app.features.collection

import com.nuvio.app.features.catalog.CatalogPage
import com.nuvio.app.features.home.MetaPreview

fun tmdbPresets(): List<TmdbPresetSource> = listOf(
    TmdbPresetSource("Marvel Studios", company("Marvel Studios", 420)),
    TmdbPresetSource("Walt Disney Pictures", company("Walt Disney Pictures", 2)),
    TmdbPresetSource("Pixar", company("Pixar", 3)),
    TmdbPresetSource("Lucasfilm", company("Lucasfilm", 1)),
    TmdbPresetSource("Warner Bros.", company("Warner Bros.", 174)),
    TmdbPresetSource("Netflix", network("Netflix", 213)),
    TmdbPresetSource("HBO", network("HBO", 49)),
    TmdbPresetSource("Disney+", network("Disney+", 2739)),
    TmdbPresetSource("Prime Video", network("Prime Video", 1024)),
    TmdbPresetSource("Hulu", network("Hulu", 453)),
    TmdbPresetSource("Apple TV+", network("Apple TV+", 2552)),
)

private fun List<MetaPreview>.sortedFor(sortBy: String?): List<MetaPreview> =
    when (sortBy) {
        TmdbCollectionSort.ORIGINAL.value -> this
        TmdbCollectionSort.VOTE_AVERAGE_DESC.value -> sortedWith(
            compareByDescending<MetaPreview> { it.imdbRating?.toDoubleOrNull() ?: -1.0 }
                .thenByDescending { it.rawReleaseDate ?: it.releaseInfo.orEmpty() },
        )
        TmdbCollectionSort.VOTE_COUNT_DESC.value -> sortedByDescending { it.voteCount ?: 0 }
        TmdbCollectionSort.RELEASE_DATE_DESC.value,
        TmdbCollectionSort.FIRST_AIR_DATE_DESC.value -> sortedByDescending { it.rawReleaseDate ?: it.releaseInfo.orEmpty() }
        TmdbCollectionSort.POPULAR_DESC.value,
        null,
        "" -> this
        else -> this
    }

fun CollectionSource.tmdbType(): TmdbCollectionSourceType =
    tmdbSourceType
        ?.let { raw -> runCatching { TmdbCollectionSourceType.valueOf(raw.uppercase()) }.getOrNull() }
        ?: TmdbCollectionSourceType.DISCOVER

fun CollectionSource.tmdbMediaType(): TmdbCollectionMediaType =
    TmdbCollectionMediaType.fromString(mediaType)

private fun company(title: String, id: Int) = CollectionSource(
    provider = "tmdb",
    tmdbSourceType = TmdbCollectionSourceType.COMPANY.name,
    title = title,
    tmdbId = id,
    mediaType = TmdbCollectionMediaType.MOVIE.name,
    sortBy = TmdbCollectionSort.POPULAR_DESC.value,
)

private fun network(title: String, id: Int) = CollectionSource(
    provider = "tmdb",
    tmdbSourceType = TmdbCollectionSourceType.NETWORK.name,
    title = title,
    tmdbId = id,
    mediaType = TmdbCollectionMediaType.TV.name,
    sortBy = TmdbCollectionSort.POPULAR_DESC.value,
)

fun movieSort(sortBy: String?): String =
    when (sortBy) {
        TmdbCollectionSort.FIRST_AIR_DATE_DESC.value -> TmdbCollectionSort.RELEASE_DATE_DESC.value
        TmdbCollectionSort.ORIGINAL.value -> TmdbCollectionSort.POPULAR_DESC.value
        TmdbCollectionSort.VOTE_COUNT_DESC.value -> TmdbCollectionSort.VOTE_COUNT_DESC.value
        null, "" -> TmdbCollectionSort.POPULAR_DESC.value
        else -> sortBy
    }

fun tvSort(sortBy: String?): String =
    when (sortBy) {
        TmdbCollectionSort.RELEASE_DATE_DESC.value -> TmdbCollectionSort.FIRST_AIR_DATE_DESC.value
        TmdbCollectionSort.ORIGINAL.value -> TmdbCollectionSort.POPULAR_DESC.value
        TmdbCollectionSort.VOTE_COUNT_DESC.value -> TmdbCollectionSort.VOTE_COUNT_DESC.value
        null, "" -> TmdbCollectionSort.POPULAR_DESC.value
        else -> sortBy
    }

fun CollectionSource.discoverType(): TmdbCollectionMediaType =
    if (tmdbType() == TmdbCollectionSourceType.NETWORK) TmdbCollectionMediaType.TV else tmdbMediaType()

fun collectionPage(
    previews: List<MetaPreview>,
    sourceType: TmdbCollectionSourceType,
    sortBy: String?,
    page: Int = 1,
    actualPage: Int? = null,
    totalPages: Int? = null,
): CatalogPage {
    val items = when (sourceType) {
        TmdbCollectionSourceType.LIST -> previews.sortedFor(sortBy).distinctBy { it.type to it.id }
        TmdbCollectionSourceType.COLLECTION -> previews.sortedFor(sortBy).distinctBy { it.id }
        TmdbCollectionSourceType.PERSON, TmdbCollectionSourceType.DIRECTOR ->
            previews.distinctBy { it.type to it.id }.sortedFor(sortBy)
        else -> previews.distinctBy { it.id }
    }
    val more = (actualPage ?: page) < (totalPages ?: page) && items.isNotEmpty()
    return CatalogPage(items, items.size, if (more) page + 1 else null)
}
