package com.nuvio.app.features.home

import com.nuvio.app.features.catalog.CatalogPage
import com.nuvio.app.features.catalog.mergeCatalogItems

/** Appends the later pages of a row, keeping the items already shown first and in order. */
internal fun HomeCatalogSection.extendedWith(
    laterPages: CatalogPage,
    continuation: DesktopRowContinuation,
): HomeCatalogSection =
    copy(
        items = mergeCatalogItems(items, laterPages.items).take(DESKTOP_HOME_ROW_ITEM_LIMIT),
        availableItemCount = continuation.rawItemCount + laterPages.rawItemCount,
        hasMore = laterPages.nextSkip != null,
    )

/**
 * True when [fresh], a newly loaded first page, is the start of this row, which an earlier load
 * already completed. Keeping this row then avoids shrinking it back to one page while the home is
 * reloaded for each addon manifest that arrives during startup.
 */
internal fun HomeCatalogSection.continuesWith(fresh: HomeCatalogSection): Boolean {
    if (fresh.items.isEmpty() || items.size <= fresh.items.size || target != fresh.target) return false
    return items.asSequence().take(fresh.items.size).map(MetaPreview::stableKey).toList() ==
        fresh.items.map(MetaPreview::stableKey)
}
