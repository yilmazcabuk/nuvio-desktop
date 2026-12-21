package com.nuvio.app.features.tmdb

data class TmdbRegionalRatings(val region: String?, val certifications: List<String?>) {
    fun firstRating(): String? = certifications.firstNotNullOfOrNull { it?.trim()?.takeIf(String::isNotBlank) }
}

fun selectTmdbAgeRating(language: String, ratings: List<TmdbRegionalRatings>): String? {
    val byRegion = ratings.associateBy { it.region?.uppercase() }
    return preferredAgeRatingRegions(language).firstNotNullOfOrNull { byRegion[it]?.firstRating() }
        ?: ratings.firstNotNullOfOrNull { it.firstRating() }
}

data class TmdbProductionFacts(
    val title: String?,
    val name: String?,
    val originalTitle: String?,
    val originalName: String?,
    val releaseDate: String?,
    val firstAirDate: String?,
    val lastAirDate: String?,
    val runtime: Int?,
    val episodeRunTime: List<Int>,
    val productionCountries: List<String?>,
    val originCountry: List<String>,
) {
    val localizedTitle: String? get() = listOf(title, name).firstNotNullOfOrNull { it?.trim()?.takeIf(String::isNotBlank) }
    val original: String? get() = originalTitle ?: originalName
    val releaseInfo: String? get() = releaseDate ?: firstAirDate
    val runtimeMinutes: Int? get() = runtime ?: episodeRunTime.firstOrNull()
    val countries: List<String> get() = productionCountries.mapNotNull { it?.trim()?.takeIf(String::isNotBlank) }
        .ifEmpty { originCountry.filter(String::isNotBlank) }

    fun lastAirDateFor(mediaType: String): String? =
        lastAirDate?.trim()?.takeIf { it.isNotBlank() && mediaType == "tv" }
}
