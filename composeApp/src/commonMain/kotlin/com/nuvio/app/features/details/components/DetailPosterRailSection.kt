package com.nuvio.app.features.details.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nuvio.app.isDesktop
import com.nuvio.app.core.ui.nuvioHorizontalScrollBleed
import com.nuvio.app.core.ui.NuvioShelfSection
import com.nuvio.app.core.ui.nuvioShelfHoverOverdraw
import com.nuvio.app.core.ui.PosterLandscapeAspectRatio
import com.nuvio.app.core.ui.SkeletonPoster
import com.nuvio.app.core.ui.landscapePosterWidth
import com.nuvio.app.core.ui.rememberPosterCardStyleUiState
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.home.PosterShape
import com.nuvio.app.features.home.components.HomePosterCard
import com.nuvio.app.features.home.stableKey
import com.nuvio.app.features.watching.application.WatchingState
import com.nuvio.app.features.details.DetailBackdropRequest
import com.nuvio.app.features.details.detailBackdropRequest
import com.nuvio.app.features.details.loadDetailBackdrop
import com.nuvio.app.features.tmdb.TmdbSettingsRepository

@Composable
fun DetailPosterRailSection(
    title: String,
    items: List<MetaPreview>,
    watchedKeys: Set<String>,
    modifier: Modifier = Modifier,
    fullyWatchedSeriesKeys: Set<String> = emptySet(),
    showHeader: Boolean = true,
    headerHorizontalPadding: Dp = 0.dp,
    horizontalScrollPadding: Dp = 0.dp,
    sourceLabel: String? = null,
    onPosterClick: ((MetaPreview) -> Unit)? = null,
    onPosterLongClick: ((MetaPreview) -> Unit)? = null,
) {
    if (items.isEmpty()) return
    val posterCardStyle = rememberPosterCardStyleUiState()
    val tmdbSettings by remember {
        TmdbSettingsRepository.ensureLoaded()
        TmdbSettingsRepository.uiState
    }.collectAsStateWithLifecycle()

    val rowHoverInset = if (isDesktop) DetailRailHoverInset else 0.dp
    val rowEdgePadding = headerHorizontalPadding + horizontalScrollPadding + rowHoverInset

    Column(modifier = modifier.fillMaxWidth()) {
        NuvioShelfSection(
            title = if (showHeader) title else "",
            entries = items,
            rowModifier = Modifier
                .nuvioHorizontalScrollBleed(horizontalScrollPadding)
                .nuvioShelfHoverOverdraw(rowHoverInset),
            headerHorizontalPadding = headerHorizontalPadding,
            rowContentPadding = PaddingValues(
                start = rowEdgePadding,
                top = rowHoverInset,
                end = rowEdgePadding,
                bottom = rowHoverInset,
            ),
            key = { item -> item.stableKey() },
        ) { item ->
            val landscape = posterCardStyle.catalogLandscapeModeEnabled || item.posterShape == PosterShape.Landscape
            val localizedBackdrop = rememberDetailBackdrop(
                detailBackdropRequest(
                    id = item.id,
                    type = item.type,
                    language = tmdbSettings.language,
                    landscape = landscape,
                    artworkEnabled = tmdbSettings.enabled && tmdbSettings.useArtwork,
                ),
            )
            if (localizedBackdrop.isLoading) {
                SkeletonPoster(
                    modifier = Modifier.width(landscapePosterWidth(posterCardStyle.widthDp)),
                    aspectRatio = PosterLandscapeAspectRatio,
                    cornerRadius = posterCardStyle.cornerRadiusDp.dp,
                    showLabels = !posterCardStyle.hideLabelsEnabled,
                    showDetail = false,
                )
            } else {
                val cardItem = remember(item, localizedBackdrop.url) {
                    localizedBackdrop.url?.let { item.copy(banner = it) } ?: item
                }
                HomePosterCard(
                    item = cardItem,
                    useLandscapeBackdropMode = landscape,
                    showLandscapeOverlay = false,
                    isWatched = WatchingState.isPosterWatched(
                        watchedKeys = watchedKeys,
                        item = item,
                        fullyWatchedSeriesKeys = fullyWatchedSeriesKeys,
                    ),
                    onClick = onPosterClick?.let { { it(item) } },
                    onLongClick = onPosterLongClick?.let { { it(item) } },
                )
            }
        }

        sourceLabel
            ?.takeIf { it.isNotBlank() }
            ?.let { label ->
                Text(
                    text = label,
                    modifier = Modifier
                        .align(Alignment.End)
                        .padding(end = headerHorizontalPadding, top = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
    }
}

private val DetailRailHoverInset = 20.dp
@Composable
private fun rememberDetailBackdrop(request: DetailBackdropRequest?): DetailBackdrop {
    var backdrop by remember(request) {
        mutableStateOf(DetailBackdrop(isLoading = request != null))
    }
    LaunchedEffect(request) {
        if (request != null) {
            backdrop = DetailBackdrop(url = loadDetailBackdrop(request), isLoading = false)
        }
    }
    return backdrop
}

private data class DetailBackdrop(val url: String? = null, val isLoading: Boolean)
