package com.nuvio.app.features.simkl

import com.nuvio.app.core.storage.PreferenceStorage
import com.nuvio.app.core.storage.ProfileScopedKey

internal object SimklSyncStorage : PreferenceStorage("nuvio_simkl_sync") {
    private const val payloadKey = "simkl_sync_snapshot"

    fun loadPayload(): String? =
        store.getString(ProfileScopedKey.of(payloadKey))

    fun savePayload(payload: String) {
        store.putString(ProfileScopedKey.of(payloadKey), payload)
    }

    fun removeProfile(profileId: Int) {
        store.remove(ProfileScopedKey.of(payloadKey, profileId))
    }
}
