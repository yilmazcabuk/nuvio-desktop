package com.nuvio.app.features.profiles

import com.nuvio.app.core.storage.PreferenceStorage

internal object ProfilePinCacheStorage : PreferenceStorage("nuvio_profile_pin_cache") {
    fun loadPayload(profileIndex: Int): String? =
        store.getString(key(profileIndex))

    fun savePayload(profileIndex: Int, payload: String) {
        store.commitString(key(profileIndex), payload)
    }

    fun removePayload(profileIndex: Int) {
        store.commitString(key(profileIndex), null)
    }

    private fun key(profileIndex: Int): String =
        "profile_pin_$profileIndex"
}
