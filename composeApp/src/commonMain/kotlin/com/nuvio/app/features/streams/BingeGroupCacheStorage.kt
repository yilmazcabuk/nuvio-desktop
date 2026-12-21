package com.nuvio.app.features.streams

import com.nuvio.app.core.storage.PreferenceStorage
import com.nuvio.app.core.storage.ProfileScopedKey

internal object BingeGroupCacheStorage : PreferenceStorage("nuvio_binge_group_cache") {
    fun load(hashedKey: String): String? =
        store.getString(ProfileScopedKey.of(hashedKey))

    fun save(hashedKey: String, value: String) {
        store.putString(ProfileScopedKey.of(hashedKey), value)
    }

    fun remove(hashedKey: String) {
        store.remove(ProfileScopedKey.of(hashedKey))
    }
}
