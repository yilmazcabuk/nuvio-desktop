package com.nuvio.app.features.watched

import com.nuvio.app.core.storage.PlatformPreferences
import com.nuvio.app.core.storage.ProfileScopedKey
import com.nuvio.app.isDesktop

object WatchedStorage {
    internal val store = PlatformPreferences("nuvio_watched")
    private val payloadKey = if (isDesktop) "watched" else "watched_payload"

    fun loadPayload(profileId: Int): String? = store.getString(ProfileScopedKey.of(payloadKey, profileId))

    fun savePayload(profileId: Int, payload: String) {
        store.putString(ProfileScopedKey.of(payloadKey, profileId), payload)
    }
}
