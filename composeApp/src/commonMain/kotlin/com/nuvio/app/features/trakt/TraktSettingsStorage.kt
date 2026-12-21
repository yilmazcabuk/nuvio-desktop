package com.nuvio.app.features.trakt

import com.nuvio.app.core.storage.ProfilePayloadStorage
import com.nuvio.app.core.storage.ProfileScopedKey

internal object TraktSettingsStorage : ProfilePayloadStorage(
    name = "nuvio_trakt_settings",
    mobileKey = "trakt_settings_payload",
    desktopKey = "trakt_settings",
) {
    private const val pendingWatchProgressSourceKey = "pending_watch_progress_source"

    fun loadPendingWatchProgressSourcePayload(profileId: Int): String? =
        store.getString(ProfileScopedKey.of(pendingWatchProgressSourceKey, profileId))

    fun savePendingWatchProgressSourcePayload(profileId: Int, payload: String) {
        store.putString(ProfileScopedKey.of(pendingWatchProgressSourceKey, profileId), payload)
    }

    fun clearPendingWatchProgressSourcePayload(profileId: Int) {
        store.remove(ProfileScopedKey.of(pendingWatchProgressSourceKey, profileId))
    }
}
