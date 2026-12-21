package com.nuvio.app.features.search

import com.nuvio.app.features.catalog.CatalogTarget
import com.nuvio.app.features.home.HomeCatalogSection
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.search.application.DiscoverState
import com.nuvio.app.features.search.application.SearchState
import com.nuvio.app.features.search.domain.DiscoverCatalog

typealias SearchUiState = SearchState<HomeCatalogSection>
typealias DiscoverUiState = DiscoverState<DiscoverCatalogOption, MetaPreview>
typealias SearchEmptyStateReason = com.nuvio.app.features.search.application.SearchEmptyStateReason
typealias DiscoverEmptyStateReason = com.nuvio.app.features.search.application.DiscoverEmptyStateReason

data class DiscoverCatalogOption(
    override val key: String,
    val addonName: String,
    val manifestUrl: String,
    override val type: String,
    val catalogId: String,
    val catalogName: String,
    override val genreOptions: List<String> = emptyList(),
    override val genreRequired: Boolean = false,
    val supportsPagination: Boolean = false,
    val server: CatalogTarget.Server? = null,
) : DiscoverCatalog
