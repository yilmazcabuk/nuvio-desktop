package com.nuvio.app.features.home

import com.nuvio.app.features.catalog.CatalogPage
import kotlin.math.absoluteValue
import kotlin.random.Random

/**
 * Desktop home rows show up to [DESKTOP_HOME_ROW_ITEM_LIMIT] items, which can take several catalog
 * pages. Fetching every page before a row is shown makes the home wait for the slowest chain of
 * requests on each launch, so a row first shows its first page and is completed once the home is
 * visible.
 */
const val DESKTOP_HOME_ROW_ITEM_LIMIT = 64
const val DESKTOP_HOME_ROW_MAX_PAGES = 4

/** Where a desktop home row continues after the pages loaded so far. */
data class DesktopRowContinuation(
    val nextSkip: Int,
    val rawItemCount: Int,
    val pagesFetched: Int,
)

/** How to continue a row after its first page, or null when there is nothing more to load. */
fun desktopRowContinuation(
    supportsPagination: Boolean,
    firstPage: CatalogPage,
    itemCount: Int,
): DesktopRowContinuation? {
    val nextSkip = firstPage.nextSkip
    if (!supportsPagination || nextSkip == null || itemCount >= DESKTOP_HOME_ROW_ITEM_LIMIT) return null
    return DesktopRowContinuation(
        nextSkip = nextSkip,
        rawItemCount = firstPage.rawItemCount,
        pagesFetched = 1,
    )
}

const val HOME_HERO_ITEM_LIMIT = 8
const val HOME_COLLECTION_HERO_SOURCE_LIMIT = 6
const val HOME_COLLECTION_HERO_SOURCE_ITEM_LIMIT = 8

fun collectionHeroItems(sourceResults: List<List<MetaPreview>>, requestKey: String): List<MetaPreview> {
    val random = Random(requestKey.hashCode().absoluteValue + 7)
    return roundRobinCollectionHeroItems(sourceResults)
        .distinctBy { it.stableKey() }
        .shuffled(random)
        .take(HOME_HERO_ITEM_LIMIT)
}

private fun roundRobinCollectionHeroItems(sourceResults: List<List<MetaPreview>>): List<MetaPreview> {
    val iterators = sourceResults.filter { it.isNotEmpty() }.map { it.iterator() }
    if (iterators.isEmpty()) return emptyList()
    val merged = mutableListOf<MetaPreview>()
    var hasMore = true
    while (hasMore && merged.size < HOME_COLLECTION_HERO_SOURCE_LIMIT * HOME_COLLECTION_HERO_SOURCE_ITEM_LIMIT) {
        hasMore = false
        iterators.forEach { iterator ->
            if (iterator.hasNext()) {
                merged.add(iterator.next())
                hasMore = true
            }
        }
    }
    return merged
}
