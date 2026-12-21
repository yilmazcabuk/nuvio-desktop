package com.nuvio.app.features.tracking

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrackingRatingServiceTest {
    private val media = TrackingMediaReference(TrackingMediaKind.SHOW, title = "Example")
    private var profileId = 1
    private val first = Provider(TrackingProviderId.MDBLIST)
    private val second = Provider(TrackingProviderId.SIMKL)
    private val providers = listOf(first, second).associateBy { it.providerId }
    private val connected = MutableStateFlow(providers.keys)
    private val settings = object : TrackingRatingSettings {
        override val changes = MutableStateFlow<TrackingProviderId?>(first.providerId)
        override var source: TrackingProviderId?
            get() = changes.value
            set(value) { changes.value = value }
    }
    private val service = TrackingRatingService(
        activeProfileId = { profileId },
        settings = settings,
        connectedProviderIds = connected,
        ratingProvider = providers::get,
        ratingProviders = { providers.values },
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun observerFollowsSelectedSourceAccountAndProviderChanges() = runTest {
        val states = mutableListOf<TrackingRatingState>()
        backgroundScope.launch { service.observe(media).toList(states) }
        runCurrent()
        second.changes.value = 7.0
        runCurrent()
        first.changes.value = 5.0
        runCurrent()
        connected.value = setOf(second.providerId)
        runCurrent()
        service.setSource(second.providerId)
        runCurrent()
        service.setSource(null)
        runCurrent()

        assertEquals(
            listOf(
                TrackingRatingState(first.providerId, 4.0),
                TrackingRatingState(first.providerId, 5.0),
                TrackingRatingState(),
                TrackingRatingState(second.providerId, 7.0),
                TrackingRatingState(),
            ),
            states,
        )
        assertEquals(1, second.enabledCount)
        assertNull(settings.source)
    }

    @Test
    fun onlyConnectedProvidersSupportingTheMediaCanWrite() = runTest {
        first.supported = false
        assertFalse(service.current(media).isAvailable)
        assertFalse(service.rate(media, 8))
        first.supported = true
        connected.value = emptySet()
        assertFalse(service.rate(media, 8))
        assertEquals(0, first.writes)
    }

    @Test
    fun savedAndClearedRatingsTakePrecedenceUntilTheProviderCatchesUp() = runTest {
        assertTrue(service.rate(media, 10))
        assertEquals(10.0, service.current(media).rating)
        first.changes.value = 10.0
        assertEquals(10.0, service.current(media).rating)
        first.changes.value = 9.0
        assertEquals(9.0, service.current(media).rating)

        assertTrue(service.rate(media, null))
        assertNull(service.current(media).rating)
        first.changes.value = null
        assertNull(service.current(media).rating)
        first.changes.value = 1.0
        assertEquals(1.0, service.current(media).rating)
    }

    @Test
    fun pendingRatingStaysWithOriginalProfileProviderAndEpisode() = runTest {
        val episode = media.copy(episode = TrackingEpisode(season = 2, number = 1))
        first.onWrite = { profile, value ->
            assertEquals(1, profile)
            assertEquals(8, value)
            profileId = 2
            TrackingMutationResult(attemptedCount = 1)
        }
        assertTrue(service.rate(episode, 8))
        assertEquals(4.0, service.current(episode).rating)
        profileId = 1
        assertEquals(8.0, service.current(episode).rating)
        assertEquals(4.0, service.current(media).rating)
        assertEquals(4.0, service.current(media.copy(episode = TrackingEpisode(1, 1))).rating)
        service.setSource(second.providerId)
        assertEquals(4.0, service.current(episode).rating)
    }

    @Test
    fun invalidIncompleteAndFailedWritesDoNotOverrideProviderRating() = runTest {
        assertFailsWith<IllegalArgumentException> { service.rate(media, 0) }
        assertFailsWith<IllegalArgumentException> { service.rate(media, 11) }
        assertEquals(0, first.writes)
        first.onWrite = { _, _ -> TrackingMutationResult(attemptedCount = 1, notFoundCount = 1) }
        assertFalse(service.rate(media, 9))
        first.onWrite = { _, _ -> error("offline") }
        assertFalse(service.rate(media, null))
        first.onWrite = { _, _ -> throw CancellationException("cancelled") }
        assertFailsWith<CancellationException> { service.rate(media, 1) }
        assertEquals(4.0, service.current(media).rating)
    }

    private class Provider(override val providerId: TrackingProviderId) : TrackingRatingProvider {
        override val changes = MutableStateFlow<Double?>(4.0)
        var supported = true
        var enabledCount = 0
        var writes = 0
        var onWrite: (Int, Int?) -> TrackingMutationResult = { _, _ -> TrackingMutationResult(attemptedCount = 1) }

        override fun supports(media: TrackingMediaReference) = supported
        override fun rating(media: TrackingMediaReference) = changes.value
        override fun onEnabled() { enabledCount++ }

        override suspend fun rate(profileId: Int, media: TrackingMediaReference, rating: Int?): TrackingMutationResult {
            writes++
            return onWrite(profileId, rating)
        }
    }
}
