package com.nuvio.app.core.ui

import coil3.Extras
import coil3.request.ImageRequest
import coil3.request.maxBitmapSize
import coil3.size.Precision
import coil3.size.Scale
import coil3.size.Size
import kotlin.math.ceil

private const val DesktopHeroMaxDecodeSizePx = 2048

/** Request a playable image from the desktop decoder. Unset keeps the first frame. */
internal val NuvioAnimatedImageKey = Extras.Key<Boolean?>(default = null)

/** Leave room for the pointer zoom, then round up to avoid a new decode for each small resize. */
internal fun desktopArtworkBucket(longEdgeDp: Float, density: Float): Int {
    val pixels = longEdgeDp * density * 1.1f
    return (ceil(pixels / 64f).toInt() * 64).coerceIn(64, DesktopHeroMaxDecodeSizePx)
}

/** Display and prefetch must agree on the decode size and animated cache key. */
internal fun ImageRequest.Builder.applyDesktopImageOptions(
    scaling: NuvioDesktopImageScaling,
    animated: Boolean,
): ImageRequest.Builder = apply {
    if (scaling != NuvioDesktopImageScaling.Disabled) {
        val longEdgePx = if (scaling is NuvioDesktopImageScaling.Card) scaling.longEdgePx else DesktopHeroMaxDecodeSizePx
        if (longEdgePx != null) {
            size(longEdgePx)
            scale(Scale.FIT)
            // Don't let a small thumbnail satisfy a larger request after moving to a high-DPI screen.
            if (scaling is NuvioDesktopImageScaling.Card) memoryCacheKeyExtra("nuvio.longEdgePx", longEdgePx.toString())
        } else {
            maxBitmapSize(Size(DesktopHeroMaxDecodeSizePx, DesktopHeroMaxDecodeSizePx))
        }
        precision(Precision.INEXACT)
    }
    if (animated) {
        extras[NuvioAnimatedImageKey] = true
        memoryCacheKeyExtra("nuvio.animated", "true")
    }
}
