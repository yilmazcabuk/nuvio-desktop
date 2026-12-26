package com.nuvio.app.core.ui

import coil3.PlatformContext
import coil3.request.ImageRequest
import coil3.size.Precision
import coil3.size.Scale
import coil3.size.Size
import com.nuvio.app.features.home.components.PosterPrefetchRequest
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
            val scaling = NuvioPosterShape.Poster.desktopPosterScaling(basePosterWidthDp = 154, density = 1.5f)
            val display = assertNotNull(
                url.withDesktopImageOptions(PlatformContext.INSTANCE, scaling, animated),
            )
            val prefetch = PosterPrefetchRequest(url, null, scaling, animated).build(PlatformContext.INSTANCE)
            for (request in listOf(display, prefetch)) {
                assertEquals(url, request.data)
                assertEquals(Size(384, 384), request.sizeResolver.size())
                assertEquals("384", request.memoryCacheKeyExtras["nuvio.longEdgePx"])
                assertEquals(Scale.FIT, request.scale)
                assertEquals(Precision.INEXACT, request.precision)
                assertEquals(if (animated) true else null, request.extras[NuvioAnimatedImageKey])
                assertEquals(if (animated) "true" else null, request.memoryCacheKeyExtras["nuvio.animated"])
            }
        }
    }

    @Test
    fun decodeBucketsAccountForShapeZoomAndDisplayDensity() {
        assertEquals(256, NuvioPosterShape.Poster.desktopPosterScaling(154, 1f).longEdgePx)
        assertEquals(192, NuvioPosterShape.Square.desktopPosterScaling(154, 1f).longEdgePx)
        assertEquals(320, NuvioPosterShape.Landscape.desktopPosterScaling(154, 1f).longEdgePx)
        assertEquals(512, NuvioPosterShape.Poster.desktopPosterScaling(154, 2f).longEdgePx)
        assertEquals(192, desktopArtworkBucket(128f, 1f))
        assertEquals(192, desktopArtworkBucket(129f, 1f))
        assertEquals(2048, desktopArtworkBucket(2000f, 2f))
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
