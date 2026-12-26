package com.nuvio.app.features.watchprogress

import com.nuvio.app.core.storage.PreferenceStorage
import com.nuvio.app.core.storage.ProfileScopedKey

internal object WatchProgressStorage : PreferenceStorage("nuvio_watch_progress") {
    private val payloadKey = "watch_progress"

    fun loadPayload(profileId: Int): String? = store.getString(ProfileScopedKey.of(payloadKey, profileId))

    fun savePayload(profileId: Int, payload: String) {
        store.putString(ProfileScopedKey.of(payloadKey, profileId), payload)
    }
}
