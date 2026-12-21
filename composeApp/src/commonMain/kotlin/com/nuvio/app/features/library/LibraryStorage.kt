package com.nuvio.app.features.library

import com.nuvio.app.core.storage.PreferenceStorage
import com.nuvio.app.core.storage.ProfileScopedKey
import com.nuvio.app.isDesktop

internal object LibraryStorage : PreferenceStorage("nuvio_library") {
    private val payloadKey = if (isDesktop) "library" else "library_payload"

    fun loadPayload(profileId: Int): String? = store.getString(ProfileScopedKey.of(payloadKey, profileId))

    fun savePayload(profileId: Int, payload: String) {
        store.putString(ProfileScopedKey.of(payloadKey, profileId), payload)
    }
}
