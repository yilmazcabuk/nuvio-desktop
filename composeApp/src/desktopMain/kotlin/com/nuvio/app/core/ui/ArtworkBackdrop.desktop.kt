package com.nuvio.app.core.ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import coil3.BitmapImage
import coil3.Image
import coil3.asImage
import coil3.toBitmap
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.SamplingMode
import kotlin.math.ceil
import kotlin.math.sqrt

internal actual fun sampleArtwork(image: Image): ArtworkSample? {
    if (image.width <= 0 || image.height <= 0) return null
    val scale = sqrt(12_544.0 / image.width / image.height).coerceAtMost(1.0)
    val width = ceil(image.width * scale).toInt()
    val height = ceil(image.height * scale).toInt()
    val bitmap = Bitmap()
    if (!bitmap.allocPixels(ImageInfo.makeN32Premul(width, height))) return null
    val source = when (image) {
        is BitmapImage -> image.bitmap.peekPixels()
        is AnimatedSkiaImage -> image.firstFrame.peekPixels()
        else -> null
    } ?: return null
    source.use { pixels ->
        bitmap.peekPixels()?.use { target ->
            if (!pixels.scalePixels(target, SamplingMode.DEFAULT)) return null
        } ?: return null
    }
    return ArtworkSample(bitmap.asComposeImageBitmap(), bitmap.asImage())
}

internal actual fun prepareArtworkBackdrop(image: Image): ImageBitmap {
    val source = image.toBitmap()
    val info = ImageInfo(source.width, source.height, ColorType.RGBA_8888, ColorAlphaType.UNPREMUL)
    val bytes = requireNotNull(source.readPixels(info, source.width * 4))
    blurBackdropRgba(bytes, source.width, source.height)
    return Bitmap().apply {
        check(installPixels(info, bytes, source.width * 4))
    }.asComposeImageBitmap()
}
