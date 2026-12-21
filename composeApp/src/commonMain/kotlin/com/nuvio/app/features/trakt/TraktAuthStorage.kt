package com.nuvio.app.features.trakt

import com.nuvio.app.core.storage.PreferenceStorage
import com.nuvio.app.core.storage.ProfileScopedKey
import com.nuvio.app.isDesktop

internal object TraktAuthStorage : PreferenceStorage("nuvio_trakt_auth") {
    private const val legacyPayloadKey = "trakt_auth"
    private const val payloadKey = "trakt_auth_payload"

    fun loadPayload(profileId: Int): String? =
        store.getString(ProfileScopedKey.of(payloadKey, profileId))
            ?: migrateLegacyPrimaryProfilePayload(profileId)

    fun savePayload(profileId: Int, payload: String) {
        store.putString(ProfileScopedKey.of(payloadKey, profileId), payload)
    }

    fun removeProfile(profileId: Int) {
        store.remove(ProfileScopedKey.of(payloadKey, profileId))
    }

    private fun migrateLegacyPrimaryProfilePayload(profileId: Int): String? {
        if (!isDesktop || profileId != 1) return null
        val payload = store.getString(legacyPayloadKey)?.takeIf { it.isNotBlank() } ?: return null
        store.putString(ProfileScopedKey.of(payloadKey, profileId), payload)
        store.remove(legacyPayloadKey)
        return payload
    }
}
