package com.nuvio.app.features.home.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import com.nuvio.app.core.ui.NuvioAsyncImage
import com.nuvio.app.core.ui.NuvioDesktopImageScaling
import com.nuvio.app.isIos

@Composable
internal expect fun CollectionCardRemoteImage(
    imageUrl: String,
    staticImageUrl: String? = null,
    contentDescription: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    animateIfPossible: Boolean = false,
)

/** iOS uses Coil's URL defaults. Android and desktop share the existing collection cache keys. */
@Composable
internal fun CollectionCardPoster(
    imageUrl: String,
    contentDescription: String,
    modifier: Modifier,
    contentScale: ContentScale,
) {
    val model = if (isIos) {
        imageUrl
    } else {
        val context = LocalPlatformContext.current
        remember(context, imageUrl) {
            ImageRequest.Builder(context)
                .data(imageUrl)
                .memoryCacheKey("home-collection:$imageUrl")
                .diskCacheKey(imageUrl)
                .build()
        }
    }
    NuvioAsyncImage(
        model = model,
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = contentScale,
        desktopImageScaling = NuvioDesktopImageScaling.Card,
    )
}
