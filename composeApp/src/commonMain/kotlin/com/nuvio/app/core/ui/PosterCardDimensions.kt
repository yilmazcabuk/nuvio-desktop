package com.nuvio.app.core.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

internal const val PosterLandscapeAspectRatio = 1.77f
internal const val NuvioDesktopCatalogPosterScale = 1.4f
private const val PosterLandscapeWidthScale = 180f / 110f

internal fun catalogPosterBaseWidthDp(basePosterWidthDp: Int): Int =
    (basePosterWidthDp * NuvioDesktopCatalogPosterScale).roundToInt()

internal fun landscapePosterWidth(basePosterWidthDp: Int): Dp =
    (basePosterWidthDp * PosterLandscapeWidthScale).dp

internal fun landscapePosterHeightForWidth(width: Dp): Dp =
    (width.value / PosterLandscapeAspectRatio).dp
