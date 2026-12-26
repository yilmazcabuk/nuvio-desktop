package com.nuvio.app.features.profiles

import com.nuvio.app.core.storage.PreferenceStorage

internal object AvatarStorage : PreferenceStorage(
    "nuvio_avatars",
) {
    private val payloadKey = "avatars"

    fun loadPayload(): String? = store.getString(payloadKey)
    fun savePayload(payload: String) = store.putString(payloadKey, payload)
}
