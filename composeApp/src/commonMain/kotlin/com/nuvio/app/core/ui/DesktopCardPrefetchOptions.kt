package com.nuvio.app.core.ui

import coil3.Extras
import coil3.request.ImageRequest
import coil3.size.Precision
import coil3.size.Scale

private const val DesktopHeroMaxDecodeSizePx = 2048

/** Request a playable image from the desktop decoder. Unset keeps the first frame. */
internal val NuvioAnimatedImageKey = Extras.Key<Boolean?>(default = null)

internal fun ImageRequest.Builder.applyDesktopCardPrefetchOptions(
    animated: Boolean = false,
): ImageRequest.Builder = applyDesktopImageOptions(NuvioDesktopImageScaling.Card, animated)

/** Display and prefetch must agree on the decode size and animated cache key. */
internal fun ImageRequest.Builder.applyDesktopImageOptions(
    scaling: NuvioDesktopImageScaling,
    animated: Boolean,
): ImageRequest.Builder = apply {
    if (scaling != NuvioDesktopImageScaling.Disabled) {
        // FIT bounds the long edge to avoid large 4K textures while scrolling.
        size(if (scaling == NuvioDesktopImageScaling.Card) DesktopCardDecodeSizePx else DesktopHeroMaxDecodeSizePx)
        scale(Scale.FIT)
        precision(Precision.INEXACT)
    }
    if (animated) {
        extras[NuvioAnimatedImageKey] = true
        memoryCacheKeyExtra("nuvio.animated", "true")
    }
}
