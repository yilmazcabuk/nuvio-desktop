package com.nuvio.app.features.watchprogress

import com.nuvio.app.core.sync.TransitionTestLock
import kotlin.test.Test
import kotlin.test.assertTrue

class MetadataResolutionRetryCoordinatorTest {
    @Test
    fun `provider change during metadata batch schedules one follow up`() {
        val coordinator = MetadataResolutionRetryCoordinator(TransitionTestLock)

        assertTrue(coordinator.requestForProviders("provider-a"))
        val firstResolution = coordinator.beginResolution("provider-a")
        assertTrue(!coordinator.requestForProviders("provider-b"))

        assertTrue(coordinator.finishResolution(firstResolution, "provider-b"))
        assertTrue(!coordinator.requestForProviders("provider-b"))

        val followUpResolution = coordinator.beginResolution("provider-b")
        assertTrue(!coordinator.finishResolution(followUpResolution, "provider-b"))
    }

    @Test
    fun `provider observed before metadata fetch does not schedule redundant follow up`() {
        val coordinator = MetadataResolutionRetryCoordinator(TransitionTestLock)
        val resolution = coordinator.beginResolution(providerFingerprint = null)

        assertTrue(!coordinator.requestForProviders("provider-a"))
        coordinator.providersObservedBeforeFetch(
            resolutionGeneration = resolution,
            providerFingerprint = "provider-a",
        )

        assertTrue(!coordinator.finishResolution(resolution, "provider-a"))
        assertTrue(!coordinator.requestForProviders("provider-a"))
    }

    @Test
    fun `completion from replaced metadata batch cannot schedule retry`() {
        val coordinator = MetadataResolutionRetryCoordinator(TransitionTestLock)
        val replacedResolution = coordinator.beginResolution("provider-a")
        val activeResolution = coordinator.beginResolution("provider-b")

        assertTrue(!coordinator.finishResolution(replacedResolution, "provider-c"))
        assertTrue(!coordinator.finishResolution(activeResolution, "provider-b"))
    }
}
