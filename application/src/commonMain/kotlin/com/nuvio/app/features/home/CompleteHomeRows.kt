package com.nuvio.app.features.home

import com.nuvio.app.features.catalog.CatalogPage
import com.nuvio.app.features.catalog.mergeCatalogItems
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** Partial catalog failures leave the remaining sources available for the home hero. */
suspend fun <Source> loadCollectionHero(
    sources: List<Source>,
    requestKey: String,
    load: suspend (Source) -> List<MetaPreview>,
): List<MetaPreview> = coroutineScope {
    val results = sources.take(HOME_COLLECTION_HERO_SOURCE_LIMIT).map { source ->
        async {
            try {
                load(source)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emptyList()
            }
        }
    }.awaitAll()
    collectionHeroItems(results, requestKey)
}

/** Fetches the pages of a desktop row after the ones already loaded, up to the row limit. */
suspend fun loadRemainingDesktopRow(
    continuation: DesktopRowContinuation,
    loadedItemCount: Int,
    load: suspend (skip: Int, maxItems: Int) -> CatalogPage,
): CatalogPage {
    var items = emptyList<MetaPreview>()
    var rawItemCount = 0
    var nextSkip: Int? = continuation.nextSkip
    var pagesFetched = continuation.pagesFetched
    while (
        nextSkip != null &&
        loadedItemCount + items.size < DESKTOP_HOME_ROW_ITEM_LIMIT &&
        pagesFetched < DESKTOP_HOME_ROW_MAX_PAGES
    ) {
        val page = load(nextSkip, DESKTOP_HOME_ROW_ITEM_LIMIT - loadedItemCount - items.size)
        items = mergeCatalogItems(items, page.items)
        rawItemCount += page.rawItemCount
        nextSkip = page.nextSkip
        pagesFetched++
    }
    return CatalogPage(
        items = items,
        rawItemCount = rawItemCount,
        nextSkip = nextSkip,
    )
}
