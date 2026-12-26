package com.nuvio.app.core.ui

import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.DefaultAlpha
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.NullRequestDataException

private val AlwaysPlaying: () -> Boolean = { true }
private val NeverPlaying: () -> Boolean = { false }
private val NeverHovered: State<Boolean> = mutableStateOf(false)

internal interface AnimatedArtwork {
    fun painter(playing: () -> Boolean): Painter
}

internal sealed interface NuvioDesktopImageScaling {
    data object Auto : NuvioDesktopImageScaling
    // Known shelf sizes use the same physical-pixel bucket as prefetch. For fluid grids,
    // Coil resolves the actual layout constraints after measurement.
    data class Card(val longEdgePx: Int? = null) : NuvioDesktopImageScaling
    data object Disabled : NuvioDesktopImageScaling
}

/** Desktop only: how animated GIF / WebP artwork plays. Other platforms already animate. */
enum class NuvioDesktopAnimation {
    /** Show the first frame. */
    Off,

    /** Show the first frame until the pointer is over the image, then play. */
    OnHover,

    /** Play whenever the image is on screen. */
    Always,
}

@Composable
internal fun NuvioAsyncImage(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    placeholder: Painter? = null,
    error: Painter? = null,
    fallback: Painter? = error,
    onLoading: ((AsyncImagePainter.State.Loading) -> Unit)? = null,
    onSuccess: ((AsyncImagePainter.State.Success) -> Unit)? = null,
    onError: ((AsyncImagePainter.State.Error) -> Unit)? = null,
    alignment: Alignment = Alignment.Center,
    contentScale: ContentScale = ContentScale.Fit,
    alpha: Float = DefaultAlpha,
    colorFilter: ColorFilter? = null,
    filterQuality: FilterQuality? = null,
    clipToBounds: Boolean = true,
    desktopImageScaling: NuvioDesktopImageScaling = NuvioDesktopImageScaling.Auto,
    imageLoader: ImageLoader? = null,
    /** Desktop only: playback mode for animated GIF / WebP. */
    desktopAnimation: NuvioDesktopAnimation = NuvioDesktopAnimation.Off,
) {
    // Hover tracking only exists for On hover, so the common case pays nothing for it.
    val animation = if (desktopAnimation != NuvioDesktopAnimation.Off && LocalWindowsMotion.current.enabled) {
        desktopAnimation
    } else NuvioDesktopAnimation.Off
    val hoverSource = if (animation == NuvioDesktopAnimation.OnHover) {
        remember { MutableInteractionSource() }
    } else {
        null
    }
    val hovered: State<Boolean> = hoverSource?.collectIsHoveredAsState() ?: NeverHovered
    val playing: () -> Boolean = when (animation) {
        NuvioDesktopAnimation.Always -> AlwaysPlaying
        NuvioDesktopAnimation.OnHover -> remember(hovered) { { hovered.value } }
        NuvioDesktopAnimation.Off -> NeverPlaying
    }
    val imageModifier =
        if (hoverSource != null) modifier.hoverable(hoverSource) else modifier
    val animated = animation != NuvioDesktopAnimation.Off

    val context = LocalPlatformContext.current
    val requestModel = remember(context, model, desktopImageScaling, animated) {
        model.withDesktopImageOptions(context, desktopImageScaling, animated)
    }
    val transform: (AsyncImagePainter.State) -> AsyncImagePainter.State = remember(
        placeholder,
        error,
        fallback,
        playing,
    ) {
        transform@{ state ->
            when (state) {
                is AsyncImagePainter.State.Loading -> {
                    placeholder?.let { state.copy(painter = it) } ?: state
                }
                is AsyncImagePainter.State.Success -> {
                    val image = state.result.image
                    if (image is AnimatedArtwork) {
                        return@transform state.copy(painter = image.painter(playing))
                    }
                    state
                }
                is AsyncImagePainter.State.Error -> {
                    val fallbackPainter = if (state.result.throwable is NullRequestDataException) {
                        fallback ?: error
                    } else {
                        error
                    }
                    fallbackPainter?.let { state.copy(painter = it) } ?: state
                }
                AsyncImagePainter.State.Empty -> state
            }
        }
    }
    val onState: ((AsyncImagePainter.State) -> Unit)? = remember(onLoading, onSuccess, onError) {
        if (onLoading == null && onSuccess == null && onError == null) {
            null
        } else {
            { state ->
                when (state) {
                    is AsyncImagePainter.State.Loading -> onLoading?.invoke(state)
                    is AsyncImagePainter.State.Success -> onSuccess?.invoke(state)
                    is AsyncImagePainter.State.Error -> onError?.invoke(state)
                    AsyncImagePainter.State.Empty -> Unit
                }
            }
        }
    }

    AsyncImage(
        model = requestModel,
        imageLoader = imageLoader ?: SingletonImageLoader.get(context),
        contentDescription = contentDescription,
        modifier = imageModifier,
        transform = transform,
        onState = onState,
        alignment = alignment,
        contentScale = contentScale,
        alpha = alpha,
        colorFilter = colorFilter,
        filterQuality = filterQuality ?: FilterQuality.Medium,
        clipToBounds = clipToBounds,
    )
}

/**
 * Prepares the request. Animated playback is opt-in; the memory-cache key records it so an animated and a
 * still copy of one URL never share an entry.
 */
internal fun Any?.withDesktopImageOptions(
    context: PlatformContext,
    desktopImageScaling: NuvioDesktopImageScaling,
    animated: Boolean,
): ImageRequest? {
    if (this == null) return null

    val builder = if (this is ImageRequest) {
        newBuilder()
    } else {
        ImageRequest.Builder(context).data(this)
    }
    return builder.applyDesktopImageOptions(desktopImageScaling, animated).build()
}
