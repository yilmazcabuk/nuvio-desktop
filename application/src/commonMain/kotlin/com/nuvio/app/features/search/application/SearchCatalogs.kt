package com.nuvio.app.features.search.application

import com.nuvio.app.features.search.domain.canReuseRequestState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch

/** A provider may be active before any compatible catalogs are available. */
data class CatalogSources<Catalog>(
    val catalogs: List<Catalog>,
    val hasActiveSources: Boolean = catalogs.isNotEmpty(),
    val hasPendingManifests: Boolean = false,
    val manifestError: String? = null,
    val hideUnreleasedContent: Boolean = false,
)

class SearchCatalog<Section>(
    val key: String,
    val load: suspend (query: String, forceRefresh: Boolean) -> Section,
)

enum class SearchEmptyStateReason {
    NoActiveAddons,
    NoSearchCatalogs,
    NoResults,
    RequestFailed,
}

data class SearchState<Section>(
    val isLoading: Boolean = false,
    val sections: List<Section> = emptyList(),
    val emptyStateReason: SearchEmptyStateReason? = null,
    val errorMessage: String? = null,
)

class SearchCatalogs<Section : Any>(
    private val scope: CoroutineScope,
    private val failureMessage: suspend (Throwable) -> String? = { it.message },
) {
    private data class Request(
        val query: String,
        val catalogKeys: List<String>,
        val hideUnreleasedContent: Boolean,
        val hasPendingManifests: Boolean,
    )

    private val results = MutableStateFlow(SearchState<Section>())
    val state: StateFlow<SearchState<Section>> = results.asStateFlow()
    private var lastRequest: Request? = null
    private var activeJob: Job? = null

    fun clear() {
        activeJob?.cancel()
        lastRequest = null
        results.value = SearchState()
    }

    fun search(query: String, sources: CatalogSources<SearchCatalog<Section>>, forceRefresh: Boolean = false) {
        val normalized = query.trim()
        if (normalized.isEmpty()) return clear()
        val pending = sources.hasPendingManifests
        val catalogs = sources.catalogs
        if (catalogs.isEmpty()) {
            activeJob?.cancel()
            lastRequest = null
            results.value = SearchState(
                isLoading = pending,
                emptyStateReason = when {
                    pending -> null
                    sources.hasActiveSources -> SearchEmptyStateReason.NoSearchCatalogs
                    sources.manifestError != null -> SearchEmptyStateReason.RequestFailed
                    else -> SearchEmptyStateReason.NoActiveAddons
                },
                errorMessage = sources.manifestError.takeUnless { sources.hasActiveSources },
            )
            return
        }

        val request = Request(normalized.lowercase(), catalogs.map { it.key }, sources.hideUnreleasedContent, pending)
        if (canReuseRequestState(forceRefresh, request, lastRequest)) return
        activeJob?.cancel()
        lastRequest = request
        results.value = SearchState(isLoading = true)
        activeJob = scope.launch {
            // Each source can finish independently, but results always follow source order.
            val responses = MutableList<Result<Section>?>(catalogs.size) { null }
            channelFlow<IndexedValue<Result<Section>>> {
                catalogs.forEachIndexed { index, catalog ->
                    launch {
                        val response = runCatching { catalog.load(normalized, forceRefresh) }
                            .onFailure { if (it is CancellationException) throw it }
                        send(IndexedValue(index, response))
                    }
                }
            }.collect { (index, response) ->
                responses[index] = response
                if (response.isSuccess) {
                    ensureActive()
                    results.value = SearchState(
                        isLoading = true,
                        sections = responses.mapNotNull { it?.getOrNull() },
                    )
                }
            }
            val completed = responses.filterNotNull()
            val sections = completed.mapNotNull { it.getOrNull() }
            val allFailed = completed.isNotEmpty() && completed.all { it.isFailure }
            val errorMessage = if (allFailed) {
                completed.firstNotNullOfOrNull { it.exceptionOrNull()?.let { error -> failureMessage(error) } }
            } else null
            ensureActive()
            results.value = SearchState(
                isLoading = sections.isEmpty() && pending,
                sections = sections,
                emptyStateReason = when {
                    sections.isNotEmpty() || pending -> null
                    allFailed -> SearchEmptyStateReason.RequestFailed
                    else -> SearchEmptyStateReason.NoResults
                },
                errorMessage = errorMessage,
            )
        }
    }
}
