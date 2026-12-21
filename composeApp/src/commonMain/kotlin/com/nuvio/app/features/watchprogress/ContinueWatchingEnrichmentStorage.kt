package com.nuvio.app.features.watchprogress

import com.nuvio.app.core.storage.PreferenceStorage
import com.nuvio.app.core.storage.ProfileScopedKey
import com.nuvio.app.isDesktop

internal object ContinueWatchingEnrichmentStorage : PreferenceStorage(
    if (isDesktop) "nuvio_continue_watching_enrichment" else "nuvio_cw_enrichment",
) {
    fun loadPayload(key: String): String? =
        store.getString(key.scopedKey())

    fun savePayload(key: String, payload: String) {
        store.putString(key.scopedKey(), payload)
    }

    fun removePayload(key: String) {
        store.remove(key.scopedKey())
    }

    private fun String.scopedKey(): String =
        if (isDesktop) ProfileScopedKey.of("continue_watching_enrichment_$this") else this
}
