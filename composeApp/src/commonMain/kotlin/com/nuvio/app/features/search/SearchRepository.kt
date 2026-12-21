package com.nuvio.app.features.search

import com.nuvio.app.features.addons.ManagedAddon
import com.nuvio.app.features.home.HomeCatalogSection
import com.nuvio.app.features.search.application.DiscoverCatalogs
import com.nuvio.app.features.search.application.SearchCatalogs
import com.nuvio.app.features.servers.serverMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow

object SearchRepository {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val searches = SearchCatalogs<HomeCatalogSection>(scope) { it.serverMessage() ?: it.message }
    private val discover = DiscoverCatalogs(
        scope = scope,
        feed = DiscoverCatalogFeed,
        loadCatalogKey = DiscoverSelectionStorage::loadCatalogKey,
        saveCatalogKey = DiscoverSelectionStorage::saveCatalogKey,
    )

    val uiState: StateFlow<SearchUiState> = searches.state
    val discoverUiState: StateFlow<DiscoverUiState> = discover.state

    fun search(query: String, addons: List<ManagedAddon>, forceRefresh: Boolean = false) {
        if (query.isBlank()) return clear()
        searches.search(query, SearchCatalogAdapter(addons).searches(), forceRefresh)
    }

    fun clear() = searches.clear()

    fun reset() {
        searches.clear()
        discover.reset()
    }

    fun refreshDiscover(addons: List<ManagedAddon>, forceRefresh: Boolean = false) =
        discover.refresh(SearchCatalogAdapter(addons).discover(), forceRefresh)

    fun selectDiscoverType(type: String) = discover.selectType(type)
    fun selectDiscoverCatalog(catalogKey: String) = discover.selectCatalog(catalogKey)
    fun selectDiscoverGenre(genre: String?) = discover.selectGenre(genre)
    fun loadMoreDiscover() = discover.loadMore()
}
