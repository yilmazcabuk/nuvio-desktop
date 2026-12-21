package com.nuvio.app.features.mdblist

data class MdbListSettings(
    val enabled: Boolean = false,
    val apiKey: String = "",
    val useImdb: Boolean = true,
    val useTmdb: Boolean = true,
    val useTomatoes: Boolean = true,
    val useMetacritic: Boolean = true,
    val useTrakt: Boolean = true,
    val useLetterboxd: Boolean = true,
    val useAudience: Boolean = true,
    val useMal: Boolean = true,
    val showOnHero: Boolean = false,
    val accountScope: MdbListAuthScope? = null,
) {
    val hasApiKey: Boolean
        get() = apiKey.isNotBlank()

    val hasCredentials: Boolean
        get() = hasApiKey || accountScope != null

    val isActive: Boolean
        get() = enabled && hasCredentials

    fun isProviderEnabled(providerId: String): Boolean =
        when (providerId) {
            RatingProviders.PROVIDER_IMDB -> useImdb
            RatingProviders.PROVIDER_TMDB -> useTmdb
            RatingProviders.PROVIDER_TOMATOES -> useTomatoes
            RatingProviders.PROVIDER_METACRITIC -> useMetacritic
            RatingProviders.PROVIDER_TRAKT -> useTrakt
            RatingProviders.PROVIDER_LETTERBOXD -> useLetterboxd
            RatingProviders.PROVIDER_AUDIENCE -> useAudience
            RatingProviders.PROVIDER_MAL -> useMal
            else -> false
        }

    fun enabledProvidersInPriorityOrder(): List<String> =
        RatingProviders.PROVIDER_PRIORITY_ORDER.filter(::isProviderEnabled)
}

object RatingProviders {
    const val PROVIDER_IMDB = "imdb"
    const val PROVIDER_TMDB = "tmdb"
    const val PROVIDER_TOMATOES = "tomatoes"
    const val PROVIDER_METACRITIC = "metacritic"
    const val PROVIDER_TRAKT = "trakt"
    const val PROVIDER_LETTERBOXD = "letterboxd"
    const val PROVIDER_AUDIENCE = "audience"
    const val PROVIDER_MAL = "mal"

    val PROVIDER_PRIORITY_ORDER = listOf(
        PROVIDER_IMDB,
        PROVIDER_TMDB,
        PROVIDER_TOMATOES,
        PROVIDER_METACRITIC,
        PROVIDER_TRAKT,
        PROVIDER_LETTERBOXD,
        PROVIDER_AUDIENCE,
        PROVIDER_MAL,
    )
}
