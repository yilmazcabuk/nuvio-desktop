package com.nuvio.app.features.watchprogress

import com.nuvio.app.core.storage.PreferenceStorage
import com.nuvio.app.core.storage.ProfileScopedKey
import com.nuvio.app.isDesktop

internal object WatchProgressStorage : PreferenceStorage("nuvio_watch_progress") {
    private val payloadKey = if (isDesktop) "watch_progress" else "watch_progress_payload"

    fun loadPayload(profileId: Int): String? = store.getString(ProfileScopedKey.of(payloadKey, profileId))

    fun savePayload(profileId: Int, payload: String) {
        store.putString(ProfileScopedKey.of(payloadKey, profileId), payload)
    }
}
