package com.nuvio.app.core.ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import coil3.Image
import coil3.toBitmap
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo

internal actual fun sampleArtwork(image: Image): ArtworkSample? = null

internal actual fun prepareArtworkBackdrop(image: Image): ImageBitmap {
    val source = image.toBitmap()
    val info = ImageInfo(source.width, source.height, ColorType.RGBA_8888, ColorAlphaType.UNPREMUL)
    val bytes = requireNotNull(source.readPixels(info, source.width * 4))
    blurBackdropRgba(bytes, source.width, source.height)
    return Bitmap().apply {
        check(installPixels(info, bytes, source.width * 4))
    }.asComposeImageBitmap()
}
