package com.nuvio.app.features.collection

import androidx.compose.foundation.gestures.Orientation
import com.nuvio.app.core.ui.nuvioDesktopDragScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LocalRippleConfiguration
import com.nuvio.app.core.ui.NuvioLoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import com.nuvio.app.core.ui.NuvioAsyncImage as AsyncImage
import com.nuvio.app.core.ui.NuvioDesktopVerticalScrollbar
import com.nuvio.app.controller.ControllerFocusZone
import com.nuvio.app.controller.RegisterControllerVerticalScroll
import com.nuvio.app.controller.controllerFocusable
import com.nuvio.app.core.ui.NuvioPosterCard
import com.nuvio.app.core.ui.NuvioPosterShape
import com.nuvio.app.core.ui.NuvioScreenHeader
import com.nuvio.app.core.ui.catalogPosterBaseWidthDp
import com.nuvio.app.core.ui.desktopPageHorizontalPaddingForWidth
import com.nuvio.app.core.ui.nuvioSafeBottomPadding
import com.nuvio.app.core.ui.rememberPosterCardStyleUiState
import com.nuvio.app.core.ui.windowsGroupReveal
import com.nuvio.app.core.ui.withDuplicateSafeLazyKeys
import com.nuvio.app.features.home.HomeCatalogSection
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.library.LocalLibraryMembershipLookup
import com.nuvio.app.features.home.PosterShape
import com.nuvio.app.features.home.canOpenCatalog
import com.nuvio.app.features.home.stableKey
import com.nuvio.app.features.home.components.HomeCatalogRowSection
import com.nuvio.app.features.home.components.HomePosterHoverPreview
import com.nuvio.app.features.home.components.homeCatalogPreviewLimitForWidth
import com.nuvio.app.features.home.components.homeSectionHorizontalPaddingForWidth
import com.nuvio.app.features.watched.WatchedRepository
import com.nuvio.app.features.watching.application.WatchingState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.collections_folder_empty_items
import nuvio.composeapp.generated.resources.collections_folder_not_found
import nuvio.composeapp.generated.resources.collections_tab_all
import org.jetbrains.compose.resources.stringResource

@Composable
fun FolderDetailScreen(
    onBack: () -> Unit,
    onCatalogClick: (HomeCatalogSection) -> Unit,
    onPosterClick: (MetaPreview) -> Unit,
    onPosterLongClick: ((MetaPreview) -> Unit)? = null,
) {
    val uiState by FolderDetailRepository.uiState.collectAsState()
    val watchedUiState by remember {
        WatchedRepository.ensureLoaded()
        WatchedRepository.uiState
    }.collectAsState()
    val folder = uiState.folder
    val coverImageUrl = folder?.coverImageUrl?.takeIf { it.isNotBlank() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        if (coverImageUrl != null) {
            AsyncImage(
                model = coverImageUrl,
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = 1.06f
                        scaleY = 1.06f
                    }
                    .blur(28.dp),
                contentScale = ContentScale.Crop,
                alpha = 0.72f,
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to MaterialTheme.colorScheme.background.copy(alpha = 0.50f),
                            0.42f to MaterialTheme.colorScheme.background.copy(alpha = 0.72f),
                            1f to MaterialTheme.colorScheme.background.copy(alpha = 0.88f),
                        ),
                    ),
            )
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val desktopPagePadding = desktopPageHorizontalPaddingForWidth(maxWidth.value)
            Column(modifier = Modifier.fillMaxSize()) {
                NuvioScreenHeader(
                    title = folder?.title ?: uiState.collectionTitle,
                    modifier = Modifier.padding(horizontal = desktopPagePadding),
                    backgroundColor = Color.Transparent,
                    includeStatusBarPadding = false,
                    topPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 32.dp,
                    onBack = onBack,
                )

                if (folder == null && !uiState.isLoading) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(Res.string.collections_folder_not_found),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    return@Column
                }

                when (uiState.viewMode) {
                    FolderViewMode.TABBED_GRID -> TabbedGridContent(
                        uiState = uiState,
                        watchedKeys = watchedUiState.watchedKeys,
                        pageHorizontalPadding = desktopPagePadding,
                        modifier = Modifier.weight(1f),
                        onTabSelected = { FolderDetailRepository.selectTab(it) },
                        onPosterClick = onPosterClick,
                        onPosterLongClick = onPosterLongClick,
                    )
                    FolderViewMode.ROWS -> RowsContent(
                        uiState = uiState,
                        watchedKeys = watchedUiState.watchedKeys,
                        modifier = Modifier.weight(1f),
                        onCatalogClick = onCatalogClick,
                        onPosterClick = onPosterClick,
                        onPosterLongClick = onPosterLongClick,
                    )
                    FolderViewMode.FOLLOW_LAYOUT -> RowsContent(
                        uiState = uiState,
                        watchedKeys = watchedUiState.watchedKeys,
                        modifier = Modifier.weight(1f),
                        onCatalogClick = onCatalogClick,
                        onPosterClick = onPosterClick,
                        onPosterLongClick = onPosterLongClick,
                    )
                }
            }
        }
    }
}

@Composable
private fun TabbedGridContent(
    uiState: FolderDetailUiState,
    watchedKeys: Set<String>,
    pageHorizontalPadding: Dp = 16.dp,
    modifier: Modifier = Modifier,
    onTabSelected: (Int) -> Unit,
    onPosterClick: (MetaPreview) -> Unit,
    onPosterLongClick: ((MetaPreview) -> Unit)?,
) {
    val gridState = rememberLazyGridState()

    // Lets the controller spatial engine scroll this grid when focus reaches the bottom edge.
    val scrollViewportModifier = RegisterControllerVerticalScroll(lazyGridState = gridState)

    LaunchedEffect(gridState, uiState.selectedTabIndex, uiState.selectedTabCanLoadMore, uiState.selectedTabIsLoadingMore) {
        snapshotFlow { gridState.layoutInfo }
            .map { layoutInfo ->
                val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                lastVisible >= layoutInfo.totalItemsCount - 6
            }
            .distinctUntilChanged()
            .filter { it && uiState.selectedTabCanLoadMore && !uiState.selectedTabIsLoadingMore }
            .collect {
                FolderDetailRepository.loadMoreSelectedTab()
            }
    }

    Column(modifier = modifier.fillMaxSize()) {
        if (uiState.tabs.size > 1) {
            CompositionLocalProvider(LocalRippleConfiguration provides null) {
                ScrollableTabRow(
                    selectedTabIndex = uiState.selectedTabIndex,
                    modifier = Modifier.fillMaxWidth(),
                    edgePadding = pageHorizontalPadding,
                    containerColor = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.onBackground,
                    divider = {},
                ) {
                    uiState.tabs.forEachIndexed { index, tab ->
                        Tab(
                            selected = index == uiState.selectedTabIndex,
                            onClick = { onTabSelected(index) },
                            // Category tabs are part of the spatial grid: Up from the top poster row
                            // reaches them, Down returns to the posters and A selects a category.
                            modifier = Modifier.controllerFocusable(
                                id = "folder_tab_$index",
                                zone = ControllerFocusZone.Content,
                                groupKey = "folder_tabs",
                                selectLabel = "Select",
                                onSelect = { onTabSelected(index) },
                            ),
                            text = {
                                Text(
                                    text = if (tab.isAllTab) {
                                        stringResource(Res.string.collections_tab_all)
                                    } else {
                                        tab.label
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        val selectedTab = uiState.tabs.getOrNull(uiState.selectedTabIndex)
        if (selectedTab == null) return

        BoxWithConstraints(
            modifier = Modifier.fillMaxSize().windowsGroupReveal(
                key = uiState.selectedTabIndex,
                enabled = !selectedTab.isLoading || selectedTab.items.isNotEmpty(),
            ),
        ) {
            val posterCardStyle = rememberPosterCardStyleUiState()
            val basePosterWidthDp = catalogPosterBaseWidthDp(posterCardStyle.widthDp)
            val gridCells = GridCells.FixedSize(basePosterWidthDp.dp)

            when {
                selectedTab.isLoading && selectedTab.items.isEmpty() -> LoadingIndicator()
                selectedTab.error != null && selectedTab.items.isEmpty() -> ErrorMessage(selectedTab.error.orEmpty())
                selectedTab.items.isEmpty() -> EmptyMessage()
                else -> {
                    Box(modifier = Modifier.fillMaxSize()) {
                        LazyVerticalGrid(
                            columns = gridCells,
                            state = gridState,
                            modifier = Modifier.fillMaxSize()
                                .then(scrollViewportModifier)
                                .nuvioDesktopDragScroll(gridState, Orientation.Vertical),
                            contentPadding = PaddingValues(
                                start = pageHorizontalPadding,
                                end = pageHorizontalPadding,
                                top = 8.dp,
                                bottom = nuvioSafeBottomPadding(18.dp),
                            ),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                        ) {
                            items(
                                items = selectedTab.items.withDuplicateSafeLazyKeys { item -> item.stableKey() },
                                key = { item -> item.lazyKey },
                            ) { keyedItem ->
                                val item = keyedItem.value
                                val isWatched = WatchingState.isPosterWatched(
                                    watchedKeys = watchedKeys,
                                    item = item,
                                )
                                val itemOnLongClick = onPosterLongClick?.let { { it(item) } }
                                HomePosterHoverPreview(
                                    item = item,
                                    isWatched = isWatched,
                                    onClick = { onPosterClick(item) },
                                    onLongClick = itemOnLongClick,
                                ) { cardModifier ->
                                    NuvioPosterCard(
                                        title = item.name,
                                        imageUrl = item.poster,
                                        modifier = cardModifier,
                                        basePosterWidthDp = basePosterWidthDp,
                                        fallbackImageUrl = item.rawPosterUrl,
                                        shape = NuvioPosterShape.Poster,
                                        detailLine = item.releaseInfo,
                                        isWatched = isWatched,
                                        isInLibrary = LocalLibraryMembershipLookup.current.contains(item.id, item.type),
                                        onClick = { onPosterClick(item) },
                                        onLongClick = itemOnLongClick,
                                    )
                                }
                            }

                            if (uiState.selectedTabIsLoadingMore) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    PaginationLoadingFooter()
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
                    }
                }
            }
        }
    }
}

@Composable
private fun RowsContent(
    uiState: FolderDetailUiState,
    watchedKeys: Set<String>,
    modifier: Modifier = Modifier,
    onCatalogClick: (HomeCatalogSection) -> Unit,
    onPosterClick: (MetaPreview) -> Unit,
    onPosterLongClick: ((MetaPreview) -> Unit)?,
) {
    val sections = FolderDetailRepository.getCatalogSectionsForRows()
    val listState = rememberLazyListState()

    // Lets the controller spatial engine scroll the rows list when focus reaches the bottom edge.
    val scrollViewportModifier = RegisterControllerVerticalScroll(lazyListState = listState)

    if (uiState.isLoading && sections.isEmpty()) {
        LoadingIndicator()
        return
    }

    if (sections.isEmpty() && !uiState.isLoading) {
        EmptyMessage()
        return
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize().windowsGroupReveal(key = uiState.folder?.id)) {
        val sectionPadding = homeSectionHorizontalPaddingForWidth(maxWidth.value)
        val posterCardStyle = rememberPosterCardStyleUiState()
        val catalogPreviewLimit = homeCatalogPreviewLimitForWidth(
            maxWidthDp = maxWidth.value,
            sectionPadding = sectionPadding,
            basePosterWidthDp = posterCardStyle.widthDp,
            useLandscapeMode = posterCardStyle.catalogLandscapeModeEnabled,
        )
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .then(scrollViewportModifier)
                .nuvioDesktopDragScroll(listState, Orientation.Vertical),
            contentPadding = PaddingValues(
                bottom = nuvioSafeBottomPadding(18.dp),
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(
                items = sections.withDuplicateSafeLazyKeys { it.key },
                key = { it.lazyKey },
            ) { keyedSection ->
                val section = keyedSection.value
                HomeCatalogRowSection(
                    section = section,
                    entries = section.items,
                    sectionPadding = sectionPadding,
                    onViewAllClick = if (section.canOpenCatalog(catalogPreviewLimit)) {
                        { onCatalogClick(section) }
                    } else {
                        null
                    },
                    watchedKeys = watchedKeys,
                    onPosterClick = { onPosterClick(it) },
                    onPosterLongClick = onPosterLongClick,
                )
            }
        }
        NuvioDesktopVerticalScrollbar(
            state = listState,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .padding(vertical = 8.dp, horizontal = 4.dp),
        )
    }
}

@Composable
private fun PaginationLoadingFooter() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        NuvioLoadingIndicator(
            modifier = Modifier.size(28.dp),
        )
    }
}

@Composable
private fun LoadingIndicator() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        NuvioLoadingIndicator(
            modifier = Modifier.size(32.dp),
        )
    }
}

@Composable
private fun ErrorMessage(error: String) {
    Box(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = error,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun EmptyMessage() {
    Box(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(Res.string.collections_folder_empty_items),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

private fun PosterShape.toNuvioPosterShape(): NuvioPosterShape =
    when (this) {
        PosterShape.Poster -> NuvioPosterShape.Poster
        PosterShape.Square -> NuvioPosterShape.Square
        PosterShape.Landscape -> NuvioPosterShape.Landscape
    }
