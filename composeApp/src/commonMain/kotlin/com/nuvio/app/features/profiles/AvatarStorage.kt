package com.nuvio.app.features.profiles

import com.nuvio.app.core.storage.PreferenceStorage
import com.nuvio.app.isDesktop

internal object AvatarStorage : PreferenceStorage(
    if (isDesktop) "nuvio_avatars" else "nuvio_avatar_cache",
) {
    private val payloadKey = if (isDesktop) "avatars" else "avatar_catalog_payload"

    fun loadPayload(): String? = store.getString(payloadKey)
    fun savePayload(payload: String) = store.putString(payloadKey, payload)
}
