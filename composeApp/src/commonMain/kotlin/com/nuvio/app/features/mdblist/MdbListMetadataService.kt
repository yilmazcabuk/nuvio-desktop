package com.nuvio.app.features.mdblist

import com.nuvio.app.features.details.MetaDetails

object MdbListMetadataService {
    const val PROVIDER_IMDB = RatingProviders.PROVIDER_IMDB
    const val PROVIDER_TMDB = RatingProviders.PROVIDER_TMDB
    const val PROVIDER_TOMATOES = RatingProviders.PROVIDER_TOMATOES
    const val PROVIDER_METACRITIC = RatingProviders.PROVIDER_METACRITIC
    const val PROVIDER_TRAKT = RatingProviders.PROVIDER_TRAKT
    const val PROVIDER_LETTERBOXD = RatingProviders.PROVIDER_LETTERBOXD
    const val PROVIDER_AUDIENCE = RatingProviders.PROVIDER_AUDIENCE
    const val PROVIDER_MAL = RatingProviders.PROVIDER_MAL
    val PROVIDER_PRIORITY_ORDER = RatingProviders.PROVIDER_PRIORITY_ORDER

    private val ratingsRepository = lazy { MdbListRatingsRepository(MdbListTracker.ratings) }
    private val repository by ratingsRepository

    fun shouldFetchForMeta(
        meta: MetaDetails,
        fallbackItemId: String,
        settings: MdbListSettings,
    ): Boolean = meta.mdbListRatingId(fallbackItemId, settings.isActive, settings.enabledProvidersInPriorityOrder()) != null

    suspend fun enrichMeta(
        meta: MetaDetails,
        fallbackItemId: String,
        settings: MdbListSettings,
    ): MetaDetails {
        val enabledProviders = settings.enabledProvidersInPriorityOrder()
        val imdbId = meta.mdbListRatingId(fallbackItemId, settings.isActive, enabledProviders)
            ?: return meta.copy(externalRatings = emptyList())
        val credential = settings.credential ?: return meta.copy(externalRatings = emptyList())
        val mediaType = toMdbListMediaType(meta.type)

        val ratings = repository.getRatings(
            imdbId = imdbId,
            mediaType = mediaType,
            credential = credential,
            providers = enabledProviders,
        )

        return meta.copy(externalRatings = ratings)
    }

    fun clearCache() {
        if (ratingsRepository.isInitialized()) repository.clearCache()
    }
}
