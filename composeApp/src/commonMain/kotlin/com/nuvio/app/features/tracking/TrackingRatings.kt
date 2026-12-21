package com.nuvio.app.features.tracking

import com.nuvio.app.features.profiles.ProfileRepository

object TrackingRatings {
    const val MAX = TrackingRatingService.MAX

    private val service = TrackingRatingService(
        activeProfileId = { ProfileRepository.activeProfileId },
        settings = object : TrackingRatingSettings {
            override val changes = TrackingSettingsRepository.uiState
            override var source: TrackingProviderId?
                get() = TrackingSettingsRepository.uiState.value.ratingSource
                set(value) = TrackingSettingsRepository.setRatingSource(value)
        },
        connectedProviderIds = TrackingProviderRegistry.connectedProviderIds,
        ratingProvider = TrackingProviderRegistry::ratingProvider,
        ratingProviders = TrackingProviderRegistry::ratingProviders,
    )

    fun observe(media: TrackingMediaReference) = service.observe(media)

    fun current(media: TrackingMediaReference) = service.current(media)

    suspend fun rate(media: TrackingMediaReference, rating: Int?) = service.rate(media, rating)

    fun setSource(source: TrackingProviderId?) = service.setSource(source)
}
