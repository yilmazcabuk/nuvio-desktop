package com.nuvio.app.features.watchprogress

import com.nuvio.app.core.storage.PreferenceStorage
import com.nuvio.app.core.storage.ProfileScopedKey

internal object ContinueWatchingEnrichmentStorage : PreferenceStorage(
    "nuvio_continue_watching_enrichment",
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
        ProfileScopedKey.of("continue_watching_enrichment_$this")
}
