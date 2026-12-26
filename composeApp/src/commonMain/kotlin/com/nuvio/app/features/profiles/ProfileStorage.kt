package com.nuvio.app.features.profiles

import com.nuvio.app.core.storage.PreferenceStorage

internal object ProfileStorage : PreferenceStorage(
    "nuvio_profiles",
) {
    private val payloadKey = "profiles"

    fun loadPayload(): String? = store.getString(payloadKey)
    fun savePayload(payload: String) = store.putString(payloadKey, payload)
}
