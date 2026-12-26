package com.nuvio.app.features.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.setValue
import com.nuvio.app.core.ui.NuvioToastController
import com.nuvio.app.core.ui.ScreenActivityEffect
import com.nuvio.app.features.watching.application.WatchingState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.library_error_sort_failed
import org.jetbrains.compose.resources.getString

@Composable
internal fun rememberLibraryProviderOrders(
    profileId: Int,
    sourceMode: LibrarySourceMode,
    listKeys: List<String>,
    sortOption: LibrarySortOption,
): LibraryProviderOrders {
    var orders by remember(profileId, sourceMode, listKeys, sortOption) { mutableStateOf(LibraryProviderOrders()) }
    ScreenActivityEffect(profileId, sourceMode, listKeys, sortOption) { active ->
        if (!active) return@ScreenActivityEffect
        observeLibraryProviderOrders(sourceMode.librarySorter(), listKeys, sortOption).collect { orders = it }
    }
    ScreenActivityEffect(orders.failed) { active ->
        if (active && orders.failed) {
            val message = getString(Res.string.library_error_sort_failed)
            LibraryDisplaySettingsRepository.setSortOption(LibrarySortOption.DEFAULT)
            NuvioToastController.show(message)
        }
    }
    return orders
}

internal val EmptyVerticalProjection = LibraryVerticalProjection(
    availableSections = emptyList(),
    selectedSectionKey = null,
    availableTypes = emptyList(),
    selectedType = null,
    entries = emptyList(),
)

internal data class LibraryFilters(
    val settings: LibraryDisplaySettingsUiState,
    val genre: String?,
    val year: String?,
    val watched: LibraryWatchedFilter,
)

internal class LibraryRows(
    val filters: LibraryFilters,
    val horizontal: List<LibrarySection> = emptyList(),
    val vertical: LibraryVerticalProjection = EmptyVerticalProjection,
)

@Composable
internal fun rememberLibraryRows(
    profileId: Int,
    sections: List<LibrarySection>,
    source: LibrarySourceMode,
    orders: LibraryProviderOrders,
    filters: LibraryFilters,
    watchedKeys: Set<String>,
    seriesKeys: Set<String>,
): LibraryRows? {
    val vertical = filters.settings.layoutMode == LibraryLayoutMode.VERTICAL
    val filterWatched = vertical && filters.watched != LibraryWatchedFilter.ALL
    // Keep controls and the last rows in place during filtering, but never across profiles or sources.
    var rows by remember(profileId, source, vertical) {
        mutableStateOf<LibraryRows?>(null, referentialEqualityPolicy())
    }
    ScreenActivityEffect(
        profileId, source, sections, orders, filters,
        watchedKeys.takeIf { filterWatched }, seriesKeys.takeIf { filterWatched },
    ) { active ->
        if (!active) return@ScreenActivityEffect
        // withContext discards an outdated result if another filter supersedes this one.
        rows = withContext(Dispatchers.Default) {
            val settings = filters.settings
            val sort = if (orders.failed) LibrarySortOption.DEFAULT else settings.sortOption
            if (vertical) {
                val projection = buildLibraryVerticalProjection(
                    sections = sections,
                    sourceMode = source,
                    selectedSectionKey = settings.selectedSectionKey,
                    selectedType = settings.selectedType,
                    sortOption = sort,
                    providerOrders = orders.ranks,
                    selectedGenre = filters.genre,
                    selectedYear = filters.year,
                    watchedFilter = filters.watched,
                    isWatched = { item -> WatchingState.isPosterWatched(watchedKeys, item.type, item.id, seriesKeys) },
                )
                LibraryRows(filters, vertical = projection)
            } else {
                LibraryRows(filters, horizontal = sortLibrarySections(sections, sort, source, orders.ranks))
            }
        }
    }
    return rows
}
