package com.nuvio.app.features.watchprogress

import com.nuvio.app.features.tracking.WatchProgressSource

fun projectWatchProgressSourceEntries(
    source: WatchProgressSource,
    nuvioEntries: Collection<WatchProgressEntry>,
    providerEntries: Collection<WatchProgressEntry>,
): List<WatchProgressEntry> = if (source.providerId == null) {
    nuvioEntries.toList()
} else {
    providerEntries.toList()
}
