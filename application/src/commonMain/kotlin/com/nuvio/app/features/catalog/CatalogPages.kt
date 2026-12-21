package com.nuvio.app.features.catalog

import com.nuvio.app.features.collection.CollectionSource

interface CatalogPages {
    suspend fun addon(
        manifestUrl: String,
        type: String,
        catalogId: String,
        genre: String? = null,
        skip: Int? = null,
        maxItems: Int? = null,
        forceRefresh: Boolean = false,
    ): CatalogPage

    suspend fun tmdb(source: CollectionSource, page: Int): CatalogPage

    suspend fun trakt(source: CollectionSource, page: Int): CatalogPage

    suspend fun server(target: CatalogTarget.Server, skip: Int, limit: Int): CatalogPage
}
