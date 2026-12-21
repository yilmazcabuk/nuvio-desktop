package com.nuvio.app.features.tmdb

import com.nuvio.app.features.details.MetaCompany
import com.nuvio.app.features.details.MetaDetails
import com.nuvio.app.features.details.MetaPerson
import com.nuvio.app.features.details.MetaTrailer
import com.nuvio.app.features.details.MetaVideo
import com.nuvio.app.features.details.MoreLikeThisSource
import com.nuvio.app.features.home.MetaPreview

data class TmdbEnrichment(
    val originalTitle: String? = null,
    val localizedTitle: String?,
    val description: String?,
    val genres: List<String>,
    val backdrop: String?,
    val logo: String?,
    val poster: String?,
    val people: List<MetaPerson>,
    val director: List<String>,
    val writer: List<String>,
    val releaseInfo: String?,
    val lastAirDate: String? = null,
    val rating: Double?,
    val runtimeMinutes: Int?,
    val ageRating: String?,
    val status: String?,
    val countries: List<String>,
    val language: String?,
    val productionCompanies: List<MetaCompany>,
    val networks: List<MetaCompany>,
    val collectionName: String? = null,
    val collectionItems: List<MetaPreview> = emptyList(),
    val moreLikeThis: List<MetaPreview> = emptyList(),
    val trailers: List<MetaTrailer> = emptyList(),
) {
    fun hasContent(): Boolean =
        localizedTitle != null ||
            description != null ||
            genres.isNotEmpty() ||
            backdrop != null ||
            logo != null ||
            poster != null ||
            people.isNotEmpty() ||
            director.isNotEmpty() ||
            writer.isNotEmpty() ||
            releaseInfo != null ||
            lastAirDate != null ||
            rating != null ||
            runtimeMinutes != null ||
            ageRating != null ||
            status != null ||
            countries.isNotEmpty() ||
            language != null ||
            productionCompanies.isNotEmpty() ||
            networks.isNotEmpty() ||
            collectionItems.isNotEmpty() ||
            moreLikeThis.isNotEmpty() ||
            trailers.isNotEmpty()
}

data class TmdbEpisodeEnrichment(
    val title: String?,
    val overview: String?,
    val thumbnail: String?,
    val seasonPoster: String? = null,
    val airDate: String?,
    val runtimeMinutes: Int?,
)

fun buildStandaloneMeta(
    type: String,
    id: String,
    tmdbId: Int,
    enrichment: TmdbEnrichment,
): MetaDetails =
    MetaDetails(
        id = id,
        type = type,
        name = enrichment.localizedTitle ?: "TMDB $tmdbId",
        poster = enrichment.poster,
        background = enrichment.backdrop,
        logo = enrichment.logo,
        description = enrichment.description,
        releaseInfo = enrichment.releaseInfo,
        lastAirDate = enrichment.lastAirDate,
        status = enrichment.status,
        imdbRating = enrichment.rating?.formatTmdbRating(),
        ageRating = enrichment.ageRating,
        runtime = enrichment.runtimeMinutes?.formatRuntime(),
        genres = enrichment.genres,
        director = enrichment.director,
        writer = enrichment.writer,
        cast = enrichment.people,
        productionCompanies = enrichment.productionCompanies,
        networks = enrichment.networks,
        country = enrichment.countries.takeIf { it.isNotEmpty() }?.joinToString(", "),
        language = enrichment.language,
        moreLikeThis = enrichment.moreLikeThis,
        moreLikeThisSource = MoreLikeThisSource.TMDB.takeIf { enrichment.moreLikeThis.isNotEmpty() },
        collectionName = enrichment.collectionName,
        collectionItems = enrichment.collectionItems,
        trailers = enrichment.trailers,
    )

fun applyTmdbEnrichment(
    meta: MetaDetails,
    enrichment: TmdbEnrichment?,
    episodeMap: Map<Pair<Int, Int>, TmdbEpisodeEnrichment>,
    settings: TmdbSettings,
    tmdbIsPreferredSource: Boolean = false,
): MetaDetails {
    if (enrichment == null && episodeMap.isEmpty()) return meta

    var updated = meta

    if (enrichment != null && settings.useArtwork) {
        updated = updated.copy(
            background = enrichment.backdrop ?: updated.background,
            poster = enrichment.poster ?: updated.poster,
            logo = enrichment.logo ?: updated.logo,
        )
    }

    if (enrichment != null && settings.useBasicInfo) {
        updated = updated.copy(
            name = enrichment.localizedTitle ?: updated.name,
            description = enrichment.description ?: updated.description,
            imdbRating = updated.imdbRating?.takeIf { it.isNotBlank() }
                ?: enrichment.rating?.formatTmdbRating(),
            genres = enrichment.genres.ifEmpty { updated.genres },
        )
    }

    if (enrichment != null && settings.useDetails) {
        updated = updated.copy(
            status = enrichment.status ?: updated.status,
            ageRating = enrichment.ageRating ?: updated.ageRating,
            runtime = enrichment.runtimeMinutes?.formatRuntime() ?: updated.runtime,
            country = enrichment.countries.takeIf { it.isNotEmpty() }?.joinToString(", ") ?: updated.country,
            language = enrichment.language ?: updated.language,
        )
    }

    if (enrichment != null && settings.useCredits) {
        updated = updated.copy(
            director = enrichment.director.ifEmpty { updated.director },
            writer = enrichment.writer.ifEmpty { updated.writer },
            cast = enrichment.people.ifEmpty { updated.cast },
        )
    }

    if (enrichment != null && settings.useProductions && enrichment.productionCompanies.isNotEmpty()) {
        updated = updated.copy(productionCompanies = enrichment.productionCompanies)
    }

    if (enrichment != null && settings.useNetworks && enrichment.networks.isNotEmpty()) {
        updated = updated.copy(networks = enrichment.networks)
    }

    if (episodeMap.isNotEmpty()) {
        updated = updated.copy(
            videos = meta.videos.map { video ->
                val key = video.season?.let { season ->
                    video.episode?.let { episode -> season to episode }
                }
                val enrichmentForEpisode = key?.let(episodeMap::get)
                if (enrichmentForEpisode == null) {
                    video
                } else {
                    video.copy(
                        title = if (settings.useEpisodes) {
                            enrichmentForEpisode.title ?: video.title
                        } else {
                            video.title
                        },
                        overview = if (settings.useEpisodes) {
                            enrichmentForEpisode.overview ?: video.overview
                        } else {
                            video.overview
                        },
                        released = video.released,
                        thumbnail = if (settings.useEpisodes) {
                            enrichmentForEpisode.thumbnail ?: video.thumbnail
                        } else {
                            video.thumbnail
                        },
                        seasonPoster = if (settings.useSeasonPosters) {
                            enrichmentForEpisode.seasonPoster ?: video.seasonPoster
                        } else {
                            video.seasonPoster
                        },
                        runtime = if (settings.useEpisodes) {
                            enrichmentForEpisode.runtimeMinutes ?: video.runtime
                        } else {
                            video.runtime
                        },
                    )
                }
            },
        )
    }

    if (enrichment != null && settings.useMoreLikeThis) {
        if (tmdbIsPreferredSource || updated.moreLikeThis.isEmpty()) {
            updated = updated.copy(
                moreLikeThis = enrichment.moreLikeThis,
                moreLikeThisSource = MoreLikeThisSource.TMDB.takeIf { enrichment.moreLikeThis.isNotEmpty() },
            )
        }
    }

    if (enrichment != null && settings.useCollections) {
        updated = updated.copy(
            collectionName = enrichment.collectionName,
            collectionItems = enrichment.collectionItems,
        )
    }

    if (enrichment != null && settings.useTrailers && enrichment.trailers.isNotEmpty()) {
        updated = updated.copy(trailers = (enrichment.trailers + updated.trailers).distinctBy { it.key })
    }

    return updated
}

fun Double.formatTmdbRating(): String =
    if (this == 0.0) {
        "0.0"
    } else {
        (kotlin.math.round(this * 10.0) / 10.0).toString()
    }

private fun Int.formatRuntime(): String = "${this}m"

fun shouldPreferCrewCredits(knownForDepartment: String?): Boolean {
    val department = knownForDepartment?.trim()?.lowercase() ?: return false
    return department.isNotBlank() && department != "acting" && department != "actors"
}

fun selectPreferredCredits(
    preferCrew: Boolean,
    castCredits: List<MetaPreview>,
    crewCredits: List<MetaPreview>,
): List<MetaPreview> = when {
    preferCrew && crewCredits.isNotEmpty() -> crewCredits
    castCredits.isNotEmpty() -> castCredits
    else -> crewCredits
}

fun buildEntityMediaOrder(
    entityKind: TmdbEntityKind,
    sourceType: String,
): List<TmdbEntityMediaType> {
    if (entityKind == TmdbEntityKind.NETWORK) {
        return listOf(TmdbEntityMediaType.TV)
    }
    return when (sourceType) {
        "movie" -> listOf(TmdbEntityMediaType.MOVIE, TmdbEntityMediaType.TV)
        else -> listOf(TmdbEntityMediaType.TV, TmdbEntityMediaType.MOVIE)
    }
}

fun normalizeEntitySourceType(sourceType: String): String {
    return when (sourceType.trim().lowercase()) {
        "movie" -> "movie"
        "tv", "series", "show" -> "tv"
        else -> "tv"
    }
}
