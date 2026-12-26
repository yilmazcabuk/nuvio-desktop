package com.nuvio.app.features.catalog

import com.nuvio.app.core.ui.LocalWindowsMotion
import com.nuvio.app.core.ui.nuvioDesktopDragScroll
import androidx.compose.foundation.gestures.Orientation
import com.nuvio.app.controller.RegisterControllerVerticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import com.nuvio.app.core.ui.AnimatedArtworkMode
import com.nuvio.app.core.ui.NuvioBackButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.core.network.NetworkCondition
import com.nuvio.app.core.network.NetworkStatusRepository
import com.nuvio.app.core.ui.NuvioNetworkOfflineCard
import com.nuvio.app.core.ui.NuvioDesktopVerticalScrollbar
import com.nuvio.app.core.ui.PosterLandscapeAspectRatio
import com.nuvio.app.core.ui.catalogPosterBaseWidthDp
import com.nuvio.app.core.ui.desktopPageHorizontalPaddingForWidth
import com.nuvio.app.core.ui.landscapePosterWidth
import com.nuvio.app.core.ui.rememberPosterCardStyleUiState
import com.nuvio.app.features.library.LocalLibraryMembershipLookup
import com.nuvio.app.core.ui.posterGridColumnCountForViewport
import com.nuvio.app.core.ui.NuvioLoadingIndicator
import com.nuvio.app.core.ui.nuvioSafeBottomPadding
import com.nuvio.app.core.ui.rememberPosterCardStyleUiState
import com.nuvio.app.core.ui.windowsGroupReveal
import com.nuvio.app.core.ui.withDuplicateSafeLazyKeys
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.home.HomeCatalogSettingsRepository
import com.nuvio.app.features.home.components.HomeEmptyStateCard
import com.nuvio.app.features.home.components.HomePosterCard
import com.nuvio.app.features.home.components.prefetchDesktopPosterItems
import com.nuvio.app.features.home.stableKey
import com.nuvio.app.features.watched.WatchedRepository
import com.nuvio.app.features.watching.application.WatchingState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
fun CatalogScreen(
    title: String,
    subtitle: String,
    target: CatalogTarget,
    onBack: () -> Unit,
    onPosterClick: ((MetaPreview) -> Unit)? = null,
    onPosterLongClick: ((MetaPreview) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val uiState by CatalogRepository.uiState.collectAsStateWithLifecycle()
    val homeCatalogSettingsUiState by HomeCatalogSettingsRepository.uiState.collectAsStateWithLifecycle()
    val posterCardStyle = rememberPosterCardStyleUiState()
    val networkStatusUiState by NetworkStatusRepository.uiState.collectAsStateWithLifecycle()
    val watchedUiState by remember {
        WatchedRepository.ensureLoaded()
        WatchedRepository.uiState
    }.collectAsStateWithLifecycle()
    val fullyWatchedSeriesKeys by WatchedRepository.fullyWatchedSeriesKeys.collectAsStateWithLifecycle()
    val initialScrollPosition = remember(
        target,
        homeCatalogSettingsUiState.hideUnreleasedContent,
    ) {
        CatalogRepository.scrollPosition(
            target = target,
        )
    }
    val gridState = rememberLazyGridState(
        initialFirstVisibleItemIndex = initialScrollPosition.firstVisibleItemIndex,
        initialFirstVisibleItemScrollOffset = initialScrollPosition.firstVisibleItemScrollOffset,
    )

    // Lets the controller spatial engine scroll this grid when focus reaches the bottom edge.
    val scrollViewportModifier = RegisterControllerVerticalScroll(lazyGridState = gridState)
    var headerHeightPx by remember { mutableIntStateOf(0) }
    var observedOfflineState by remember { mutableStateOf(false) }

    LaunchedEffect(target, homeCatalogSettingsUiState.hideUnreleasedContent) {
        CatalogRepository.load(
            target = target,
        )
    }

    LaunchedEffect(gridState, target, homeCatalogSettingsUiState.hideUnreleasedContent) {
        snapshotFlow { gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset }
            .distinctUntilChanged()
            .collect { (index, offset) ->
                CatalogRepository.saveScrollPosition(
                    target = target,
                    firstVisibleItemIndex = index,
                    firstVisibleItemScrollOffset = offset,
                )
            }
    }

    LaunchedEffect(networkStatusUiState.condition, target) {
        when (networkStatusUiState.condition) {
            NetworkCondition.NoInternet,
            NetworkCondition.ServersUnreachable,
            -> {
                observedOfflineState = true
            }

            NetworkCondition.Online -> {
                if (!observedOfflineState) return@LaunchedEffect
                observedOfflineState = false
                CatalogRepository.load(
                    target = target,
                    force = true,
                )
            }

            NetworkCondition.Unknown,
            NetworkCondition.Checking,
            -> Unit
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        val pageHorizontalPadding = desktopPageHorizontalPaddingForWidth(maxWidth.value)
        val columns = remember(maxWidth, maxHeight, posterCardStyle.widthDp) {
            posterGridColumnCountForViewport(maxWidth, maxHeight, posterCardStyle.widthDp)
        }
        val basePosterWidthDp = catalogPosterBaseWidthDp(posterCardStyle.widthDp)
        val desktopCellWidthDp = if (posterCardStyle.catalogLandscapeModeEnabled) {
            landscapePosterWidth(basePosterWidthDp)
        } else {
            basePosterWidthDp.dp
        }
        val effectiveColumns = remember(
            maxWidth,
            pageHorizontalPadding,
            desktopCellWidthDp,
        ) {
            val availableWidthDp = (maxWidth.value - pageHorizontalPadding.value * 2f).coerceAtLeast(0f)
            ((availableWidthDp + 12f) / (desktopCellWidthDp.value + 12f)).toInt().coerceAtLeast(1)
        }
        val loadMoreThreshold = (effectiveColumns * 3).coerceAtLeast(18)
        LaunchedEffect(gridState, loadMoreThreshold, uiState.canLoadMore, uiState.isLoading) {
            snapshotFlow { gridState.layoutInfo }
                .map { layoutInfo ->
                    val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                    layoutInfo.totalItemsCount > 0 && lastVisible >= layoutInfo.totalItemsCount - loadMoreThreshold
                }
                .distinctUntilChanged()
                .filter { it && uiState.canLoadMore && !uiState.isLoading }
                .collect {
                    CatalogRepository.loadMore()
                }
        }
        if (uiState.items.isNotEmpty()) {
            val platformContext = coil3.compose.LocalPlatformContext.current
            val isLandscapeMode = posterCardStyle.catalogLandscapeModeEnabled
            val alwaysShowLandscapeClearlogo = posterCardStyle.alwaysShowLandscapeClearlogo
            val animatedPrefetch = LocalWindowsMotion.current.enabled && posterCardStyle.animatedArtworkMode != AnimatedArtworkMode.Off
            val prefetchAheadCount = (effectiveColumns * 3).coerceAtLeast(18)
            val prefetchBehindCount = effectiveColumns.coerceAtLeast(6)
            LaunchedEffect(
                gridState,
                uiState.items,
                prefetchAheadCount,
                prefetchBehindCount,
                isLandscapeMode,
                alwaysShowLandscapeClearlogo,
                animatedPrefetch,
            ) {
                snapshotFlow {
                    val visible = gridState.layoutInfo.visibleItemsInfo
                    val first = visible.firstOrNull()?.index ?: return@snapshotFlow null
                    val last = visible.lastOrNull()?.index ?: return@snapshotFlow null
                    first to last
                }
                    .distinctUntilChanged()
                    .collectLatest { range ->
                        if (range == null) return@collectLatest
                        delay(40L)
                        val (firstVisible, lastVisible) = range
                        prefetchDesktopPosterItems(
                            platformContext = platformContext,
                            items = uiState.items,
                            startIndex = lastVisible + 1,
                            endIndexExclusive = lastVisible + prefetchAheadCount + 1,
                            isLandscapeMode = isLandscapeMode,
                            alwaysShowLandscapeClearlogo = alwaysShowLandscapeClearlogo,
                            animated = animatedPrefetch,
                        )
                        if (firstVisible > 0) {
                            prefetchDesktopPosterItems(
                                platformContext = platformContext,
                                items = uiState.items,
                                startIndex = firstVisible - prefetchBehindCount,
                                endIndexExclusive = firstVisible,
                                isLandscapeMode = isLandscapeMode,
                                alwaysShowLandscapeClearlogo = alwaysShowLandscapeClearlogo,
                                animated = animatedPrefetch,
                            )
                        }
                    }
            }
        }
        val keyedItems = remember(uiState.items) {
            uiState.items.withDuplicateSafeLazyKeys { item -> item.stableKey() }
        }
        val gridCells = GridCells.FixedSize(desktopCellWidthDp)

        Box(modifier = Modifier.fillMaxSize()) {
            LazyVerticalGrid(
                columns = gridCells,
                state = gridState,
                modifier = Modifier.fillMaxSize()
                    .windowsGroupReveal(
                        key = uiState.items.isNotEmpty(),
                        enabled = uiState.items.isNotEmpty() || !uiState.isLoading,
                    )
                    .then(scrollViewportModifier)
                    .nuvioDesktopDragScroll(gridState, Orientation.Vertical),
                contentPadding = PaddingValues(
                    start = pageHorizontalPadding,
                    top = with(androidx.compose.ui.platform.LocalDensity.current) { headerHeightPx.toDp() } + 12.dp,
                    end = pageHorizontalPadding,
                    bottom = nuvioSafeBottomPadding(28.dp),
                ),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                if (uiState.items.isEmpty() && uiState.isLoading) {
                    items(columns * 3) {
                        CatalogSkeletonTile(
                            cornerRadiusDp = posterCardStyle.cornerRadiusDp,
                            aspectRatio = if (posterCardStyle.catalogLandscapeModeEnabled) {
                                PosterLandscapeAspectRatio
                            } else {
                                0.68f
                            },
                        )
                    }
                } else if (uiState.items.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        CatalogEmptyState(
                            errorMessage = uiState.errorMessage,
                            networkCondition = networkStatusUiState.condition,
                            onRetry = {
                                NetworkStatusRepository.requestRefresh(force = true)
                                CatalogRepository.load(
                                    target = target,
                                    force = true,
                                )
                            },
                        )
                    }
                } else {
                    items(
                        items = keyedItems,
                        key = { item -> item.lazyKey },
                        contentType = { "poster" },
                    ) { keyedItem ->
                        val item = keyedItem.value
                        val isWatched = WatchingState.isPosterWatched(
                            watchedKeys = watchedUiState.watchedKeys,
                            item = item,
                            fullyWatchedSeriesKeys = fullyWatchedSeriesKeys,
                        )
                        val isInLibrary = target !is CatalogTarget.Library &&
                            LocalLibraryMembershipLookup.current.contains(item.id, item.type)
                        val itemOnClick = remember(onPosterClick, item) { onPosterClick?.let { cb -> { cb(item) } } }
                        val itemOnLongClick = remember(onPosterLongClick, item) { onPosterLongClick?.let { cb -> { cb(item) } } }
                        HomePosterCard(
                            item = item,
                            useLandscapeBackdropMode = posterCardStyle.catalogLandscapeModeEnabled,
                            isWatched = isWatched,
                            isInLibrary = isInLibrary,
                            onClick = itemOnClick,
                            onLongClick = itemOnLongClick,
                        )
                    }
                    if (uiState.isLoading) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            CatalogLoadingFooter()
                        }
                    }
                }
            }
            NuvioDesktopVerticalScrollbar(
                state = gridState,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .padding(vertical = 8.dp, horizontal = 4.dp),
            )

            CatalogHeader(
                title = title,
                subtitle = subtitle,
                pageHorizontalPadding = pageHorizontalPadding,
                modifier = Modifier.onSizeChanged { headerHeightPx = it.height },
                onBack = onBack,
            )
        }
    }
}

@Composable
private fun CatalogHeader(
    title: String,
    subtitle: String,
    pageHorizontalPadding: Dp,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = pageHorizontalPadding)
            .padding(top = 32.dp, bottom = 12.dp),
    ) {
        NuvioBackButton(
            onClick = onBack,
            modifier = Modifier.size(48.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            iconSize = 24.dp,
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CatalogSkeletonTile(
    cornerRadiusDp: Int,
    aspectRatio: Float,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio)
            .clip(RoundedCornerShape(cornerRadiusDp.dp))
            .background(MaterialTheme.colorScheme.surface),
    )
}

@Composable
private fun CatalogEmptyState(
    errorMessage: String?,
    networkCondition: NetworkCondition,
    onRetry: (() -> Unit)? = null,
) {
    if (
        !errorMessage.isNullOrBlank() &&
        (networkCondition == NetworkCondition.NoInternet || networkCondition == NetworkCondition.ServersUnreachable)
    ) {
        NuvioNetworkOfflineCard(
            condition = networkCondition,
            onRetry = onRetry,
        )
        return
    }

    val loadFailed = !errorMessage.isNullOrBlank()
    HomeEmptyStateCard(
        title = stringResource(
            if (loadFailed) Res.string.catalog_load_failed_title else Res.string.catalog_empty_title,
        ),
        message = errorMessage ?: stringResource(Res.string.catalog_empty_message),
        actionLabel = if (loadFailed) stringResource(Res.string.action_retry) else null,
        onActionClick = if (loadFailed) onRetry else null,
    )
}

@Composable
private fun CatalogLoadingFooter() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        NuvioLoadingIndicator(
            modifier = Modifier.size(22.dp),
        )
    }
}
