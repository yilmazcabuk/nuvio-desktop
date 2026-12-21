package com.nuvio.app.features.tmdb

import com.nuvio.app.features.details.PersonDetail
import com.nuvio.app.features.home.MetaPreview

data class TmdbPersonProfile(
    val id: Int?,
    val name: String?,
    val originalName: String?,
    val biography: String?,
    val birthday: String?,
    val deathday: String?,
    val placeOfBirth: String?,
    val photo: String?,
    val knownFor: String?,
) {
    fun needsEnglishProfile(language: String): Boolean = language != "en" && (
        biography.isNullOrBlank() || (
            !isCjkLanguage(language) && name != null && containsCjkOrHangul(name) &&
                (originalName == null || containsCjkOrHangul(originalName))
            )
        )

    fun detail(
        personId: Int,
        language: String,
        unknownName: String,
        english: TmdbPersonProfile?,
        credits: TmdbFilmography,
        englishTitles: Map<Int, String>,
        preferCrewCredits: Boolean?,
    ): PersonDetail {
        val bio = if (biography.isNullOrBlank() && language != "en") english?.biography else biography
        val preferCrew = preferCrewCredits ?: shouldPreferCrewCredits(knownFor)
        return PersonDetail(
            tmdbId = id ?: personId,
            name = resolvePersonName(name, originalName, english?.name, language) ?: unknownName,
            biography = bio?.takeIf(String::isNotBlank),
            birthday = birthday?.takeIf(String::isNotBlank),
            deathday = deathday?.takeIf(String::isNotBlank),
            placeOfBirth = placeOfBirth?.takeIf(String::isNotBlank),
            profilePhoto = photo,
            knownFor = knownFor?.takeIf(String::isNotBlank),
            movieCredits = credits.preferred("movie", language, englishTitles, preferCrew),
            tvCredits = credits.preferred("tv", language, englishTitles, preferCrew),
        )
    }
}

data class TmdbFilmography(
    val cast: List<TmdbTitleCandidate>,
    val crew: List<TmdbTitleCandidate>,
) {
    fun needsEnglishTitles(language: String): Boolean =
        cast.needsEnglishTitles(language) || crew.needsEnglishTitles(language)

    fun englishTitlesById(): Map<Int, String> = (cast + crew).englishTitlesById()

    fun preferred(
        mediaType: String,
        language: String,
        englishTitles: Map<Int, String>,
        preferCrew: Boolean,
    ): List<MetaPreview> {
        val series = mediaType == "tv"
        fun List<TmdbTitleCandidate>.credits(acting: Boolean): List<MetaPreview> = asSequence()
            .filter { it.mediaType == mediaType && it.hasArtwork }
            .filterNot { series && acting && isTalkShowGuestAppearance(it.genreIds, it.character) }
            .sortedByDescending { it.voteAverage ?: 0.0 }
            .distinctBy { it.id }
            .mapNotNull { credit ->
                val date = if (series) credit.firstAirDate else credit.releaseDate
                MetaPreview(
                    id = "tmdb:${credit.id}",
                    type = if (series) "series" else "movie",
                    name = credit.displayTitle(language, englishTitles, preferName = series) ?: return@mapNotNull null,
                    poster = credit.poster ?: credit.backdrop ?: return@mapNotNull null,
                    banner = credit.backdrop,
                    description = credit.overview?.takeIf(String::isNotBlank),
                    releaseInfo = date?.take(4),
                    rawReleaseDate = date,
                    popularity = credit.popularity,
                )
            }.toList()

        return selectPreferredCredits(preferCrew, cast.credits(acting = true), crew.credits(acting = false))
    }
}
