package com.nuvio.app.features.downloads

import com.nuvio.app.core.storage.PreferenceStorage
import com.nuvio.app.core.storage.ProfileScopedKey

internal object DownloadsStorage : PreferenceStorage("nuvio_downloads") {
    fun loadPayload(profileId: Int): String? = store.getString(ProfileScopedKey.of("downloads", profileId))

    fun savePayload(profileId: Int, payload: String) {
        store.putString(ProfileScopedKey.of("downloads", profileId), payload)
    }
}
