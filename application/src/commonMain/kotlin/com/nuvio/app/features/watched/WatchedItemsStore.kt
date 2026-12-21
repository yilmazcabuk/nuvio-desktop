package com.nuvio.app.features.watched

import com.nuvio.app.features.tracking.TrackingProviderId
import com.nuvio.app.core.sync.TransitionLock

class WatchedItemsStore(private val lock: TransitionLock) {
    private val nuvioItems = mutableMapOf<String, WatchedItem>()
    private val providerItems = mutableMapOf<TrackingProviderId, MutableMap<String, WatchedItem>>()
    private val dirtyNuvioKeys = mutableSetOf<String>()
    private val dirtyProviderKeys = mutableMapOf<TrackingProviderId, MutableSet<String>>()

    fun <T> read(
        block: (
            nuvioItems: Map<String, WatchedItem>,
            providerItems: Map<TrackingProviderId, Map<String, WatchedItem>>,
            dirtyNuvioKeys: Set<String>,
            dirtyProviderKeys: Map<TrackingProviderId, Set<String>>,
        ) -> T,
    ): T = lock.locked {
        block(nuvioItems, providerItems, dirtyNuvioKeys, dirtyProviderKeys)
    }

    fun <T> update(
        block: (
            nuvioItems: MutableMap<String, WatchedItem>,
            providerItems: MutableMap<TrackingProviderId, MutableMap<String, WatchedItem>>,
            dirtyNuvioKeys: MutableSet<String>,
            dirtyProviderKeys: MutableMap<TrackingProviderId, MutableSet<String>>,
        ) -> T,
    ): T = lock.locked {
        block(nuvioItems, providerItems, dirtyNuvioKeys, dirtyProviderKeys)
    }
}
