package com.nuvio.app.features.home.components

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.interop.UIKitView
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import kotlinx.cinterop.ExperimentalForeignApi
import platform.UIKit.UIImage
import platform.UIKit.UIImageView
import platform.UIKit.UIViewContentMode

private class GifImageViewHolder {
    var imageView: UIImageView? = null

    fun clear() {
        imageView?.stopAnimating()
        imageView?.image = null
        imageView = null
    }
}

@OptIn(ExperimentalForeignApi::class)
@Composable
internal actual fun CollectionCardRemoteImage(
    imageUrl: String,
    staticImageUrl: String?,
    contentDescription: String,
    modifier: Modifier,
    contentScale: ContentScale,
    animateIfPossible: Boolean,
) {
    if (!animateIfPossible) {
        AsyncImage(
            model = imageUrl,
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = contentScale,
        )
        return
    }

    var gifImage by remember(imageUrl) { mutableStateOf(cachedGifImage(imageUrl)) }

    LaunchedEffect(imageUrl) {
        gifImage = loadGifImage(imageUrl)
    }

    val imageViewHolder = remember(imageUrl) { GifImageViewHolder() }
    DisposableEffect(imageUrl) {
        onDispose {
            imageViewHolder.clear()
        }
    }

    UIKitView(
        modifier = modifier,
        factory = {
            UIImageView().apply {
                contentMode = UIViewContentMode.UIViewContentModeScaleAspectFill
                clipsToBounds = true
                userInteractionEnabled = false
                tag = imageUrl.hashCode().toLong()
                imageViewHolder.imageView = this
                updateGifImage(gifImage)
            }
        },
        update = { imageView ->
            imageViewHolder.imageView = imageView
            if (imageView.tag != imageUrl.hashCode().toLong()) {
                imageView.tag = imageUrl.hashCode().toLong()
            }
            imageView.updateGifImage(gifImage)
        },
    )
}

private fun UIImageView.updateGifImage(image: UIImage?) {
    if (this.image != image) {
        stopAnimating()
        this.image = image
    }
    if (image != null) {
        startAnimating()
    }
}
