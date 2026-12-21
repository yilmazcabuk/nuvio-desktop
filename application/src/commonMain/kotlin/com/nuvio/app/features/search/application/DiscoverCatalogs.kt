package com.nuvio.app.features.search.application

import com.nuvio.app.features.search.domain.DiscoverCatalog
import com.nuvio.app.features.search.domain.canReuseRequestState
import com.nuvio.app.features.search.domain.resolveDiscoverCatalog
import com.nuvio.app.features.search.domain.resolveGenreSelection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The provider merges pages according to its item identity and pagination protocol. */
fun interface DiscoverFeed<Catalog, Item> {
    suspend fun load(
        catalog: Catalog,
        genre: String?,
        previous: DiscoverPage<Item>?,
        forceRefresh: Boolean,
    ): DiscoverPage<Item>
}

data class DiscoverPage<Item>(
    val items: List<Item> = emptyList(),
    val nextSkip: Int? = null,
    val consecutiveDuplicatePages: Int = 0,
)

enum class DiscoverEmptyStateReason {
    NoActiveAddons,
    NoDiscoverCatalogs,
    NoResults,
    RequestFailed,
}

data class DiscoverState<Catalog : DiscoverCatalog, Item>(
    val typeOptions: List<String> = emptyList(),
    val selectedType: String? = null,
    val catalogOptions: List<Catalog> = emptyList(),
    val selectedCatalogKey: String? = null,
    val selectedGenre: String? = null,
    val page: DiscoverPage<Item> = DiscoverPage(),
    val isLoading: Boolean = false,
    val emptyStateReason: DiscoverEmptyStateReason? = null,
    val errorMessage: String? = null,
) {
    val selectedCatalog: Catalog? get() = catalogOptions.firstOrNull { it.key == selectedCatalogKey }
    val genreOptions: List<String> get() = selectedCatalog?.genreOptions.orEmpty()
    val items: List<Item> get() = page.items
    val nextSkip: Int? get() = page.nextSkip
    val consecutiveDuplicatePages: Int get() = page.consecutiveDuplicatePages
    val canLoadMore: Boolean get() = nextSkip != null
}

class DiscoverCatalogs<Catalog : DiscoverCatalog, Item>(
    private val scope: CoroutineScope,
    private val feed: DiscoverFeed<Catalog, Item>,
    private val loadCatalogKey: () -> String?,
    private val saveCatalogKey: (String) -> Unit,
) {
    private val results = MutableStateFlow(DiscoverState<Catalog, Item>())
    val state: StateFlow<DiscoverState<Catalog, Item>> = results.asStateFlow()
    private var lastRequest: CatalogSources<Catalog>? = null
    private var activeJob: Job? = null

    fun reset() {
        activeJob?.cancel()
        lastRequest = null
        results.value = DiscoverState()
    }

    fun refresh(sources: CatalogSources<Catalog>, forceRefresh: Boolean = false) {
        if (sources.catalogs.isEmpty()) {
            activeJob?.cancel()
            lastRequest = null
            results.value = DiscoverState(
                isLoading = sources.hasPendingManifests,
                emptyStateReason = when {
                    sources.hasPendingManifests -> null
                    sources.hasActiveSources -> DiscoverEmptyStateReason.NoDiscoverCatalogs
                    sources.manifestError != null -> DiscoverEmptyStateReason.RequestFailed
                    else -> DiscoverEmptyStateReason.NoActiveAddons
                },
                errorMessage = sources.manifestError.takeUnless { sources.hasActiveSources },
            )
            return
        }
        if (canReuseRequestState(forceRefresh, sources, lastRequest)) return
        lastRequest = sources
        val current = state.value
        val selected = requireNotNull(
            resolveDiscoverCatalog(
                sources.catalogs,
                loadCatalogKey()?.trim()?.takeIf { it.isNotEmpty() },
                current.selectedCatalogKey,
            ),
        )
        load(
            selection(selected, current.selectedGenre),
            forceRefresh = forceRefresh,
        )
    }

    fun selectType(type: String) {
        val current = state.value
        if (current.selectedType == type) return
        val catalog = lastRequest?.catalogs?.firstOrNull { it.type == type }
        if (catalog == null) {
            activeJob?.cancel()
            results.value = DiscoverState(
                typeOptions = current.typeOptions,
                selectedType = type,
                emptyStateReason = DiscoverEmptyStateReason.NoDiscoverCatalogs,
            )
            return
        }
        select(catalog)
    }

    fun selectCatalog(key: String) {
        val current = state.value
        if (current.selectedCatalogKey == key) return
        current.catalogOptions.firstOrNull { it.key == key }?.let(::select)
    }

    fun selectGenre(genre: String?) {
        val current = state.value
        val catalog = current.selectedCatalog ?: return
        val selected = catalog.resolveGenreSelection(genre)
        if (current.selectedGenre != selected) load(current.copy(selectedGenre = selected))
    }

    fun loadMore() {
        val current = state.value
        if (!current.isLoading && current.canLoadMore) load(current, previous = current.page)
    }

    private fun select(catalog: Catalog) {
        saveCatalogKey(catalog.key)
        load(selection(catalog, null))
    }

    private fun selection(catalog: Catalog, genre: String?): DiscoverState<Catalog, Item> {
        val catalogs = checkNotNull(lastRequest).catalogs
        return DiscoverState(
            typeOptions = catalogs.map { it.type }.distinct(),
            selectedType = catalog.type,
            catalogOptions = catalogs.filter { it.type == catalog.type },
            selectedCatalogKey = catalog.key,
            selectedGenre = catalog.resolveGenreSelection(genre),
        )
    }

    private fun load(
        selection: DiscoverState<Catalog, Item>,
        previous: DiscoverPage<Item>? = null,
        forceRefresh: Boolean = false,
    ) {
        val catalog = selection.selectedCatalog ?: return
        activeJob?.cancel()
        val loading = selection.copy(
            isLoading = true,
            page = previous ?: DiscoverPage(),
            emptyStateReason = null,
            errorMessage = null,
        )
        results.value = loading
        activeJob = scope.launch {
            val next = try {
                val page = feed.load(catalog, selection.selectedGenre, previous, forceRefresh)
                loading.copy(
                    isLoading = false,
                    page = page,
                    emptyStateReason = if (page.items.isEmpty()) DiscoverEmptyStateReason.NoResults else null,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                loading.copy(
                    isLoading = false,
                    page = loading.page.copy(nextSkip = null),
                    emptyStateReason = DiscoverEmptyStateReason.RequestFailed,
                    errorMessage = failure.message,
                )
            }
            ensureActive()
            results.compareAndSet(loading, next)
        }
    }
}
