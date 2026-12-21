package com.nuvio.app.core.ui

import coil3.PlatformContext
import coil3.request.ImageRequest
import coil3.size.Precision
import coil3.size.Scale
import coil3.size.Size
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DesktopArtworkRequestTest {
    @Test
    fun displayedCardsReuseThePrefetchedVariant() = runBlocking {
        for (animated in listOf(false, true)) {
            val display = ImageRequest.Builder(PlatformContext.INSTANCE)
                .applyDesktopImageOptions(NuvioDesktopImageScaling.Card, animated)
                .build()
            val prefetch = ImageRequest.Builder(PlatformContext.INSTANCE)
                .applyDesktopCardPrefetchOptions(animated)
                .build()
            for (request in listOf(display, prefetch)) {
                assertEquals(Size(640, 640), request.sizeResolver.size())
                assertEquals(Scale.FIT, request.scale)
                assertEquals(Precision.INEXACT, request.precision)
                assertEquals(if (animated) true else null, request.extras[NuvioAnimatedImageKey])
                assertEquals(if (animated) "true" else null, request.memoryCacheKeyExtras["nuvio.animated"])
            }
        }
    }

    @Test
    fun disablingDesktopScalingPreservesRequestedDimensions() = runBlocking {
        val request = ImageRequest.Builder(PlatformContext.INSTANCE)
            .size(192, 96)
            .applyDesktopImageOptions(NuvioDesktopImageScaling.Disabled, animated = false)
            .build()
        assertEquals(Size(192, 96), request.sizeResolver.size())
        assertNull(request.extras[NuvioAnimatedImageKey])
    }
}
