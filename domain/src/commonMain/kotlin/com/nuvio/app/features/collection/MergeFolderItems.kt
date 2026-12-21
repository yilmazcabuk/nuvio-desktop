package com.nuvio.app.features.collection

import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.home.stableKey

fun mergeFolderItems(sources: List<List<MetaPreview>>): List<MetaPreview> {
    // Round-robin merge
    val merged = mutableListOf<MetaPreview>()
    val seenKeys = mutableSetOf<String>()
    val iterators = sources.map { it.iterator() }
    var hasMore = true
    while (hasMore) {
        hasMore = false
        for (iterator in iterators) {
            if (iterator.hasNext()) {
                val item = iterator.next()
                if (seenKeys.add(item.stableKey())) {
                    merged.add(item)
                }
                hasMore = true
            }
        }
    }
    return merged
}
