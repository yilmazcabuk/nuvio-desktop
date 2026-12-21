package com.nuvio.app.features.profiles

import com.nuvio.app.core.storage.PreferenceStorage
import com.nuvio.app.isDesktop

internal object ProfileStorage : PreferenceStorage(
    if (isDesktop) "nuvio_profiles" else "nuvio_profile_cache",
) {
    private val payloadKey = if (isDesktop) "profiles" else "profile_payload"

    fun loadPayload(): String? = store.getString(payloadKey)
    fun savePayload(payload: String) = store.putString(payloadKey, payload)
}
