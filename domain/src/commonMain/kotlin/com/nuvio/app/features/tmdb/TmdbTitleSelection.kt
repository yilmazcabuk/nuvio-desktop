package com.nuvio.app.features.tmdb

import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.home.PosterShape

data class TmdbTitleCandidate(
    val id: Int,
    val title: String? = null,
    val name: String? = null,
    val originalTitle: String? = null,
    val originalName: String? = null,
    val mediaType: String? = null,
    val poster: String? = null,
    val backdrop: String? = null,
    val banner: String? = backdrop,
    val overview: String? = null,
    val releaseDate: String? = null,
    val firstAirDate: String? = null,
    val voteAverage: Double? = null,
    val popularity: Double? = null,
    val genreIds: List<Int> = emptyList(),
    val character: String? = null,
    val hasArtwork: Boolean = poster != null || backdrop != null,
) {
    fun displayTitle(language: String, english: Map<Int, String>, preferName: Boolean = false): String? =
        resolvePersonName(
            localizedName = if (preferName) name ?: title else title ?: name,
            originalName = if (preferName) originalName ?: originalTitle else originalTitle ?: originalName,
            fallbackEnglishName = english[id],
            preferredLanguage = language,
        )
}

fun List<TmdbTitleCandidate>.hasCjkTitles(): Boolean =
    any { containsCjkOrHangul(it.title ?: it.name ?: return@any false) }

fun List<TmdbTitleCandidate>.needsEnglishTitles(language: String): Boolean =
    language != "en" && !isCjkLanguage(language) && hasCjkTitles()

fun List<TmdbTitleCandidate>.englishTitlesById(): Map<Int, String> {
    val titles = linkedMapOf<Int, String>()
    for (item in this) {
        val text = item.title?.trim()?.takeIf(String::isNotBlank)
            ?: item.name?.trim()?.takeIf(String::isNotBlank)
            ?: continue
        if (!containsCjkOrHangul(text)) titles.getOrPut(item.id) { text }
    }
    return titles
}

fun TmdbEntityRailType.voteCountFloor(): Int? = if (this == TmdbEntityRailType.TOP_RATED) 200 else null

fun List<TmdbTitleCandidate>.entityRailPage(
    mediaType: TmdbEntityMediaType,
    language: String,
    english: Map<Int, String>,
    page: Int,
    totalPages: Int,
): TmdbEntityRailPageResult {
    val series = mediaType == TmdbEntityMediaType.TV
    val items = asSequence().filter { it.id > 0 }.mapNotNull { item ->
        MetaPreview(
            id = "tmdb:${item.id}",
            type = if (series) "series" else "movie",
            name = item.displayTitle(language, english) ?: return@mapNotNull null,
            poster = item.poster ?: item.backdrop ?: return@mapNotNull null,
            banner = item.banner,
            description = item.overview?.takeIf(String::isNotBlank),
            releaseInfo = (if (series) item.firstAirDate else item.releaseDate)?.take(4),
        )
    }.take(20).toList()
    return TmdbEntityRailPageResult(items, hasMore = page < totalPages && items.isNotEmpty())
}

fun List<TmdbTitleCandidate>.recommendations(sourceType: String): List<MetaPreview> =
    asSequence().filter { it.id > 0 }.mapNotNull { item ->
        val type = when (item.mediaType?.lowercase()) {
            "tv" -> "series"
            "movie" -> "movie"
            else -> if (sourceType == "tv") "series" else "movie"
        }
        val title = listOf(item.title, item.name, item.originalTitle, item.originalName)
            .firstNotNullOfOrNull { it?.trim()?.takeIf(String::isNotBlank) } ?: return@mapNotNull null
        item.preview(type, title, item.releaseDate ?: item.firstAirDate, landscape = false)
    }.take(12).toList()

fun List<TmdbTitleCandidate>.collectionMovies(): List<MetaPreview> =
    sortedBy { it.releaseDate?.takeIf(String::isNotBlank) ?: "9999" }.mapNotNull { item ->
        val title = item.title?.trim()?.takeIf(String::isNotBlank) ?: return@mapNotNull null
        item.preview("movie", title, item.releaseDate, landscape = true)
    }

private fun TmdbTitleCandidate.preview(
    type: String,
    displayName: String,
    date: String?,
    landscape: Boolean,
) = MetaPreview(
    id = "tmdb:$id",
    type = type,
    name = displayName,
    poster = if (landscape) backdrop ?: poster else poster ?: backdrop,
    banner = banner,
    posterShape = if (landscape) PosterShape.Landscape else PosterShape.Poster,
    description = overview?.trim()?.takeIf(String::isNotBlank),
    releaseInfo = date?.take(4),
    rawReleaseDate = date,
    imdbRating = voteAverage?.formatTmdbRating(),
)

fun TmdbEntityKind.supportsRail(mediaType: TmdbEntityMediaType): Boolean =
    this != TmdbEntityKind.NETWORK || mediaType != TmdbEntityMediaType.MOVIE

fun tmdbEntityHeader(
    id: Int,
    kind: TmdbEntityKind,
    name: String?,
    fallbackName: String?,
    unknownName: String,
    logo: String? = null,
    originCountry: String? = null,
    headquarters: String? = null,
    description: String? = null,
) = TmdbEntityHeader(
    id = id,
    kind = kind,
    name = name?.takeIf(String::isNotBlank) ?: fallbackName?.takeIf(String::isNotBlank) ?: unknownName,
    logo = logo,
    originCountry = originCountry?.takeIf(String::isNotBlank),
    secondaryLabel = headquarters?.takeIf(String::isNotBlank),
    description = description?.takeIf(String::isNotBlank),
)
