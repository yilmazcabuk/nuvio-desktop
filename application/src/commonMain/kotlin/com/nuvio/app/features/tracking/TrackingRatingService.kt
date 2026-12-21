package com.nuvio.app.features.tracking

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

interface TrackingRatingProvider {
    val providerId: TrackingProviderId
    val changes: Flow<Any?>

    fun supports(media: TrackingMediaReference): Boolean

    fun rating(media: TrackingMediaReference): Double?

    suspend fun rate(profileId: Int, media: TrackingMediaReference, rating: Int?): TrackingMutationResult

    fun onEnabled() = Unit
}

data class TrackingRatingState(
    val provider: TrackingProviderId? = null,
    val rating: Double? = null,
) {
    val isAvailable: Boolean
        get() = provider != null
}

interface TrackingRatingSettings {
    val changes: Flow<Any?>
    var source: TrackingProviderId?
}

class TrackingRatingService(
    private val activeProfileId: () -> Int,
    private val settings: TrackingRatingSettings,
    private val connectedProviderIds: StateFlow<Set<TrackingProviderId>>,
    private val ratingProvider: (TrackingProviderId) -> TrackingRatingProvider?,
    private val ratingProviders: () -> Collection<TrackingRatingProvider>,
) {
    companion object {
        const val MAX = 10
    }

    private val recent = MutableStateFlow<Map<RatingKey, Double?>>(emptyMap())

    fun observe(media: TrackingMediaReference): Flow<TrackingRatingState> =
        combine(
            listOf(settings.changes, connectedProviderIds, recent) +
                ratingProviders().map(TrackingRatingProvider::changes),
        ) { current(media) }.distinctUntilChanged()

    fun current(media: TrackingMediaReference): TrackingRatingState {
        val provider = provider(media) ?: return TrackingRatingState()
        val key = media.ratingKey(activeProfileId(), provider.providerId)
        val stored = provider.rating(media)
        val overrides = recent.value
        // A pending removal is represented by a present key with a null rating.
        if (key !in overrides) return TrackingRatingState(provider.providerId, stored)
        val rating = overrides[key]
        if (rating == stored) {
            recent.update { latest -> if (latest[key] == stored) latest - key else latest }
        }
        return TrackingRatingState(provider.providerId, rating)
    }

    suspend fun rate(media: TrackingMediaReference, rating: Int?): Boolean = withContext(NonCancellable) {
        require(rating == null || rating in 1..MAX)
        val provider = provider(media) ?: return@withContext false
        val profileId = activeProfileId()
        val saved = try {
            provider.rate(profileId, media, rating).isComplete
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            false
        }
        if (saved) recent.update { it + (media.ratingKey(profileId, provider.providerId) to rating?.toDouble()) }
        saved
    }

    fun setSource(source: TrackingProviderId?) {
        settings.source = source
        source?.let(ratingProvider)?.onEnabled()
    }

    private fun provider(media: TrackingMediaReference): TrackingRatingProvider? {
        val source = settings.source ?: return null
        if (source !in connectedProviderIds.value) return null
        return ratingProvider(source)?.takeIf { it.supports(media) }
    }

    private data class RatingKey(
        val profileId: Int,
        val providerId: TrackingProviderId,
        val mediaKey: String,
        val season: Int?,
        val episodeNumber: Int?,
    )

    private fun TrackingMediaReference.ratingKey(profileId: Int, providerId: TrackingProviderId) =
        RatingKey(profileId, providerId, stableKey, episode?.season, episode?.number)
}
