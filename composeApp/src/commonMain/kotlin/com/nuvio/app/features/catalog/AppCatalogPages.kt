package com.nuvio.app.features.catalog

import com.nuvio.app.features.collection.CollectionSource
import com.nuvio.app.features.collection.TmdbCollectionSourceResolver
import com.nuvio.app.features.servers.ServerCatalog
import com.nuvio.app.features.trakt.TraktPublicListSourceResolver

object AppCatalogPages : CatalogPages {
    override suspend fun addon(
        manifestUrl: String,
        type: String,
        catalogId: String,
        genre: String?,
        skip: Int?,
        maxItems: Int?,
        forceRefresh: Boolean,
    ) = fetchCatalogPage(
        manifestUrl, type, catalogId, genre, skip = skip, maxItems = maxItems, forceRefresh = forceRefresh,
    )

    override suspend fun tmdb(source: CollectionSource, page: Int) =
        TmdbCollectionSourceResolver.resolve(source = source, page = page)

    override suspend fun trakt(source: CollectionSource, page: Int) =
        TraktPublicListSourceResolver.resolve(source = source, page = page)

    override suspend fun server(target: CatalogTarget.Server, skip: Int, limit: Int) =
        ServerCatalog.page(target, skip, limit)
}
