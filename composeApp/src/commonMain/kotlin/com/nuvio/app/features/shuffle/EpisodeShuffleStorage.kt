package com.nuvio.app.features.shuffle

import com.nuvio.app.core.storage.PreferenceStorage
import com.nuvio.app.core.storage.ProfileScopedKey

internal object EpisodeShuffleStorage : PreferenceStorage("episode_shuffle") {
    fun load(profileId: Int): String? =
        store.getString(ProfileScopedKey.of("episode_shuffle", profileId))

    fun save(profileId: Int, payload: String) {
        check(store.isInitialized)
        store.putString(ProfileScopedKey.of("episode_shuffle", profileId), payload)
    }
}
