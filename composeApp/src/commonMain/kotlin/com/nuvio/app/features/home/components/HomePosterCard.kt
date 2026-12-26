package com.nuvio.app.features.home.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.nuvio.app.core.format.formatReleaseDateForDisplay
import com.nuvio.app.core.ui.NuvioPosterCard
import com.nuvio.app.core.ui.NuvioPosterShape
import com.nuvio.app.core.ui.desktopCatalogShelfPosterBaseWidthDp
import com.nuvio.app.core.ui.rememberPosterCardStyleUiState
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.library.LocalLibraryMembershipLookup
import com.nuvio.app.features.home.PosterShape

@Composable
fun HomePosterCard(
    item: MetaPreview,
    modifier: Modifier = Modifier,
    useLandscapeBackdropMode: Boolean = false,
    isWatched: Boolean = false,
    isInLibrary: Boolean? = null,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    showLandscapeOverlay: Boolean = true,
) {
    val posterCardStyle = rememberPosterCardStyleUiState()
    val isLandscapeMode = useLandscapeBackdropMode || posterCardStyle.catalogLandscapeModeEnabled
    val artwork = item.shelfArtwork(isLandscapeMode, posterCardStyle.alwaysShowLandscapeClearlogo)
    val showOverlay = showLandscapeOverlay && artwork.showOverlay
    val detailLine = if (isLandscapeMode || posterCardStyle.hideLabelsEnabled) {
        null
    } else {
        androidx.compose.runtime.remember(item.releaseInfo) {
            item.releaseInfo?.let { formatReleaseDateForDisplay(it) }
        }
    }

    val sharedHoverSource = if (posterCardStyle.hoverPreviewEnabled) {
        remember { MutableInteractionSource() }
    } else {
        null
    }

    HomePosterHoverPreview(
        item = item,
        isWatched = isWatched,
        onClick = onClick,
        onLongClick = onLongClick,
        anchorInteractionSource = sharedHoverSource,
    ) { hoverModifier ->
        NuvioPosterCard(
            title = item.name,
            imageUrl = artwork.url,
            modifier = modifier.then(hoverModifier),
            fallbackImageUrl = artwork.fallback,
            basePosterWidthDp = desktopCatalogShelfPosterBaseWidthDp(posterCardStyle.widthDp),
            shape = artwork.shape,
            detailLine = detailLine,
            showTitleBelow = !posterCardStyle.hideLabelsEnabled,
            bottomLeftLogoUrl = if (showOverlay) item.logo else null,
            bottomLeftText = if (showOverlay && item.logo.isNullOrBlank() && !posterCardStyle.hideLabelsEnabled) item.name else null,
            isWatched = isWatched,
            isInLibrary = isInLibrary ?: LocalLibraryMembershipLookup.current.contains(item.id, item.type),
            onClick = onClick,
            onLongClick = onLongClick,
            hoverInteractionSource = sharedHoverSource,
        )
    }
}

internal data class ShelfArtwork(
    val url: String?,
    val fallback: String?,
    val shape: NuvioPosterShape,
    val showOverlay: Boolean,
)

internal fun MetaPreview.shelfArtwork(landscape: Boolean, alwaysShowLogo: Boolean): ShelfArtwork {
    if (!landscape) return ShelfArtwork(poster, rawPosterUrl, posterShape.toNuvioPosterShape(), false)
    val custom = if (alwaysShowLogo) null else landscapePoster
    return ShelfArtwork(
        url = custom ?: banner ?: poster,
        fallback = if (custom.isNullOrBlank()) rawPosterUrl else banner ?: rawPosterUrl,
        shape = NuvioPosterShape.Landscape,
        showOverlay = custom.isNullOrBlank(),
    )
}

private fun PosterShape.toNuvioPosterShape(): NuvioPosterShape =
    when (this) {
        PosterShape.Poster -> NuvioPosterShape.Poster
        PosterShape.Square -> NuvioPosterShape.Square
        PosterShape.Landscape -> NuvioPosterShape.Landscape
    }
