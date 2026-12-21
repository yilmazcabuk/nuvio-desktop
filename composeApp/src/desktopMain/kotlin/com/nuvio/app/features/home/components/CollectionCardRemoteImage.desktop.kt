package com.nuvio.app.features.home.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import com.nuvio.app.core.ui.NuvioAsyncImage as AsyncImage
import com.nuvio.app.core.ui.NuvioDesktopImageScaling
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ImageInfo

@Composable
internal actual fun CollectionCardRemoteImage(
    imageUrl: String,
    staticImageUrl: String?,
    contentDescription: String,
    modifier: Modifier,
    contentScale: ContentScale,
    animateIfPossible: Boolean,
) {
    val hoverInteractionSource = remember { MutableInteractionSource() }
    val isHovered by hoverInteractionSource.collectIsHoveredAsState()

    val shouldAnimate = animateIfPossible && (isHovered || staticImageUrl.isNullOrBlank())

    var composeBitmap by remember(imageUrl) { mutableStateOf<ImageBitmap?>(null) }

    // Prefetch as soon as the card becomes visible (not on hover) so the codec is already
    // downloaded/decoded and cached by the time the user actually hovers - hover then reads
    // straight from memory with zero network/decode delay.
    if (animateIfPossible) {
        LaunchedEffect(imageUrl) {
            if (!isGifLoadResolved(imageUrl)) {
                loadDesktopGifCodec(imageUrl)
            }
        }
    }

    if (shouldAnimate) {
        var codecHolder by remember(imageUrl) {
            mutableStateOf(cachedDesktopGif(imageUrl))
        }

        LaunchedEffect(imageUrl) {
            if (codecHolder == null && !isGifLoadResolved(imageUrl)) {
                codecHolder = loadDesktopGifCodec(imageUrl)
            }
        }

        val currentHolder = codecHolder
        if (currentHolder != null && currentHolder.frameDelaysMs.isNotEmpty()) {
            LaunchedEffect(imageUrl, currentHolder) {
                val buffers = listOf(Bitmap(), Bitmap())
                val fullBitmap = if (currentHolder.needsScale) Bitmap() else null
                try {
                    val target = ImageInfo.makeN32Premul(currentHolder.targetWidth, currentHolder.targetHeight)
                    if (!buffers.all { it.allocPixels(target) }) return@LaunchedEffect
                    val source = ImageInfo.makeN32Premul(currentHolder.width, currentHolder.height)
                    if (fullBitmap?.allocPixels(source) == false) return@LaunchedEffect

                    var frameIndex = 0
                    var back = 0
                    while (true) {
                        val decodedFrame = withContext(Dispatchers.Default) {
                            runCatching {
                                currentHolder.decodeFrame(frameIndex, buffers[back], fullBitmap)
                                buffers[back].asComposeImageBitmap()
                            }.getOrNull()
                        }
                        if (decodedFrame != null) {
                            composeBitmap = decodedFrame
                            back = 1 - back
                        }

                        delay(currentHolder.frameDelaysMs.getOrElse(frameIndex) { 100L })
                        frameIndex = (frameIndex + 1) % currentHolder.frameDelaysMs.size
                    }
                } finally {
                    composeBitmap = null
                    buffers.forEach(Bitmap::close)
                    fullBitmap?.close()
                }
            }
        }
    } else {
        composeBitmap = null
    }

    val context = LocalPlatformContext.current
    val displayImageUrl = if (animateIfPossible) {
        staticImageUrl?.takeIf { it.isNotBlank() } ?: imageUrl
    } else {
        imageUrl
    }
    val request = remember(context, displayImageUrl) {
        ImageRequest.Builder(context)
            .data(displayImageUrl)
            .memoryCacheKey("home-collection:$displayImageUrl")
            .diskCacheKey(displayImageUrl)
            .build()
    }

    Box(modifier = modifier.hoverable(hoverInteractionSource)) {
        // Stacked Base Layer: uses NuvioAsyncImage with desktop high-quality background downscaling
        AsyncImage(
            model = request,
            contentDescription = contentDescription,
            modifier = Modifier.matchParentSize(),
            contentScale = contentScale,
            filterQuality = FilterQuality.Medium,
            desktopImageScaling = NuvioDesktopImageScaling.Card,
        )

        val animatedFrame = composeBitmap
        if (animatedFrame != null) {
            Image(
                bitmap = animatedFrame,
                contentDescription = contentDescription,
                modifier = Modifier.matchParentSize(),
                contentScale = contentScale,
                filterQuality = FilterQuality.Medium,
            )
        }
    }
}
