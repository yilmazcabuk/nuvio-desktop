package com.nuvio.app.features.details

import com.nuvio.app.core.storage.PreferenceStorage
import com.nuvio.app.core.storage.ProfileScopedKey

internal object SeasonViewModeStorage : PreferenceStorage("nuvio_season_view_mode") {
    fun load(): SeasonViewMode? =
        SeasonViewMode.parse(store.getString(ProfileScopedKey.of("season_view_mode")))

    fun save(mode: SeasonViewMode) {
        store.putString(ProfileScopedKey.of("season_view_mode"), SeasonViewMode.persist(mode))
    }
}

internal val seasonViewPreference = SeasonViewPreference(
    read = SeasonViewModeStorage::load,
    save = SeasonViewModeStorage::save,
)
