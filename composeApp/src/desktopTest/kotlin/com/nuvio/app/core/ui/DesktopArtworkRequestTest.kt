package com.nuvio.app.core.ui

import coil3.PlatformContext
import coil3.request.ImageRequest
import coil3.size.Precision
import coil3.size.Scale
import coil3.size.Size
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class DesktopArtworkRequestTest {
    @Test
    fun displayedCardsReuseThePrefetchedVariant() = runBlocking {
        for (animated in listOf(false, true)) {
            val url = "https://example.com/card.gif"
            val display = assertNotNull(
                url.withDesktopImageOptions(PlatformContext.INSTANCE, NuvioDesktopImageScaling.Card, animated),
            )
            val prefetch = ImageRequest.Builder(PlatformContext.INSTANCE).data(url)
                .applyDesktopCardPrefetchOptions(animated)
                .build()
            for (request in listOf(display, prefetch)) {
                assertEquals(url, request.data)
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
        val original = ImageRequest.Builder(PlatformContext.INSTANCE)
            .data("https://example.com/cover.jpg")
            .size(192, 96)
            .build()
        val request = assertNotNull(
            original.withDesktopImageOptions(PlatformContext.INSTANCE, NuvioDesktopImageScaling.Disabled, animated = false),
        )
        assertEquals(original.data, request.data)
        assertEquals(Size(192, 96), request.sizeResolver.size())
        assertNull(request.extras[NuvioAnimatedImageKey])
    }
}
