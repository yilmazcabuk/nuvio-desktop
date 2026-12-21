package com.nuvio.app.features.simkl

import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.tracking.TrackingMediaReference
import com.nuvio.app.features.tracking.TrackingMutationResult
import com.nuvio.app.features.tracking.TrackingProviderId
import com.nuvio.app.features.tracking.TrackingRatingProvider
import kotlinx.coroutines.flow.Flow

internal object SimklRatings : TrackingRatingProvider {
    override val providerId = TrackingProviderId.SIMKL
    override val changes: Flow<Any?>
        get() = SimklSyncRepository.state

    override fun supports(media: TrackingMediaReference): Boolean =
        media.episode == null && media.hasResolvableIdentity

    override fun rating(media: TrackingMediaReference): Double? {
        SimklSyncRepository.ensureLoaded()
        return SimklSyncRepository.state.value.snapshot.ratingEntry(media)?.userRating?.toDouble()
    }

    override suspend fun rate(profileId: Int, media: TrackingMediaReference, rating: Int?): TrackingMutationResult {
        if (profileId != ProfileRepository.activeProfileId) return TrackingMutationResult(attemptedCount = 1, notFoundCount = 1)
        SimklSyncRepository.ensureLoaded()
        val snapshot = SimklSyncRepository.state.value.snapshot
        val response = SimklApi.client.execute(
            SimklApiRequest(
                method = SimklHttpMethod.POST,
                path = if (rating == null) "/sync/ratings/remove" else "/sync/ratings",
                body = buildSimklRatingBody(
                    media = snapshot.enrichMediaReference(media),
                    entry = snapshot.ratingEntry(media),
                    rating = rating,
                ),
                retryPolicy = SimklRetryPolicy.SYNC_WRITE,
            ),
        )
        val notFound = simklNotFoundCount(response.body)
        if (notFound == 0) SimklSyncRepository.commitRating(media, rating)
        return TrackingMutationResult(attemptedCount = 1, notFoundCount = notFound.coerceAtMost(1))
    }
}
